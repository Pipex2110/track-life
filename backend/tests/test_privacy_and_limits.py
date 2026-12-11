import asyncio
from datetime import datetime, timedelta, timezone
from unittest.mock import AsyncMock

import pytest
from pydantic import ValidationError

from app import main, models
from app.config import Settings, DEFAULT_JWT_SECRET
from app.maintenance import purge_expired
from app.ratelimit import RateLimiter, allow_websocket_handshake, limiter


def test_production_requires_real_jwt_secret():
    with pytest.raises(ValidationError):
        Settings(environment="production", jwt_secret=DEFAULT_JWT_SECRET, rate_limit_enabled=True)
    with pytest.raises(ValidationError):
        Settings(environment="production", jwt_secret="corto", rate_limit_enabled=True)
    Settings(environment="production", jwt_secret="x" * 40, maintenance_interval_minutes=60, rate_limit_enabled=True)
    Settings(environment="development")  # el valor por defecto solo se tolera en desarrollo


def test_location_retention_is_fixed_to_the_approved_90_days():
    assert Settings().location_retention_days == 90
    for invalid_days in (0, 1, 89, 91, -1):
        with pytest.raises(ValidationError):
            Settings(location_retention_days=invalid_days)


def test_production_requires_rate_limiting_to_remain_enabled():
    with pytest.raises(ValidationError):
        Settings(
            environment="production",
            jwt_secret="x" * 40,
            maintenance_interval_minutes=60,
            rate_limit_enabled=False,
        )


def test_production_trusts_only_exact_proxy_addresses():
    valid = dict(
        environment="production",
        jwt_secret="x" * 40,
        maintenance_interval_minutes=60,
        rate_limit_enabled=True,
    )
    Settings(**valid, trusted_proxy_ips="127.0.0.1,172.20.0.5/32")
    for proxy_range in ("172.20.0.0/24", "0.0.0.0/0", "::/0"):
        with pytest.raises(ValidationError):
            Settings(**valid, trusted_proxy_ips=proxy_range)


def test_production_requires_enabled_retention_maintenance():
    with pytest.raises(ValidationError):
        Settings(
            environment="production",
            jwt_secret="x" * 40,
            maintenance_interval_minutes=0,
        )

    # The approved 90-day policy and an active maintenance schedule are valid.
    Settings(environment="production", jwt_secret="x" * 40, maintenance_interval_minutes=60, rate_limit_enabled=True)


def test_rate_limiter_blocks_after_limit_and_recovers():
    rl = RateLimiter()
    assert all(rl.allow("k", 3, 60) for _ in range(3))
    assert rl.allow("k", 3, 60) is False
    assert rl.allow("otro", 3, 60) is True
    assert rl.allow("k", 3, 0.0) is True  # ventana ya vencida


def test_purge_removes_old_locations_and_expired_rows(db_session, user_factory):
    user = user_factory()
    old = datetime.now(timezone.utc) - timedelta(days=400)
    db_session.add_all([
        models.Location(user_id=user.id, latitude=1, longitude=1, recorded_at=old),
        models.Location(user_id=user.id, latitude=2, longitude=2, recorded_at=datetime.now(timezone.utc)),
        models.RefreshSession(user_id=user.id, token_hash="a" * 64, expires_at=old),
    ])
    old_sos = models.SosEvent(
        user_id=user.id, circle_id=None, latitude=1.0, longitude=2.0,
        message="SOS histórico", created_at=old,
    )
    db_session.add(old_sos)
    db_session.commit()
    counts = purge_expired(db_session)
    assert counts["locations"] == 1 and counts["refresh_sessions"] == 1
    assert db_session.query(models.Location).count() == 1
    # H-05 GPS retention does not silently apply to SOS event history.
    assert db_session.get(models.SosEvent, old_sos.id) is not None


def test_purge_removes_expired_trip_gps_but_preserves_trip_statistics(db_session, user_factory, monkeypatch):
    user, other_user = user_factory(), user_factory()
    now = datetime.now(timezone.utc)
    cutoff_ms = int((now - timedelta(days=90)).timestamp() * 1000)
    old_start = cutoff_ms - 1
    recent_start = cutoff_ms + 1
    db_session.add_all([
        models.TripSummary(
            user_id=user.id, client_trip_id="old-trip", start_time_ms=old_start,
            end_time_ms=old_start + 60_000, distance_meters=1250, duration_seconds=300,
            average_speed_kmh=15, max_speed_kmh=42, start_latitude=10, start_longitude=20,
            end_latitude=11, end_longitude=21,
        ),
        models.TripSummary(
            user_id=user.id, client_trip_id="recent-trip", start_time_ms=recent_start,
            end_time_ms=recent_start + 60_000, distance_meters=2500, duration_seconds=600,
            average_speed_kmh=15, max_speed_kmh=42, start_latitude=12, start_longitude=22,
            end_latitude=13, end_longitude=23,
        ),
        models.TripRoutePoint(
            user_id=user.id, client_trip_id="old-trip", point_id="old-point",
            sequence=0, recorded_at_ms=old_start, latitude=10, longitude=20,
        ),
        # A late/malformed point must still be purged when its parent trip expired.
        models.TripRoutePoint(
            user_id=user.id, client_trip_id="old-trip", point_id="late-old-point",
            sequence=1, recorded_at_ms=recent_start, latitude=10.1, longitude=20.1,
        ),
        models.TripRoutePoint(
            user_id=user.id, client_trip_id="recent-trip", point_id="recent-point",
            sequence=0, recorded_at_ms=recent_start, latitude=12, longitude=22,
        ),
        # The same client_trip_id may exist for another owner and must not be purged.
        models.TripSummary(
            user_id=other_user.id, client_trip_id="old-trip", start_time_ms=recent_start,
            end_time_ms=recent_start + 60_000, distance_meters=500, duration_seconds=120,
        ),
        models.TripRoutePoint(
            user_id=other_user.id, client_trip_id="old-trip", point_id="other-owner-point",
            sequence=0, recorded_at_ms=recent_start, latitude=14, longitude=24,
        ),
    ])
    db_session.commit()

    counts = purge_expired(db_session, now=now)

    old_trip = db_session.query(models.TripSummary).filter_by(user_id=user.id, client_trip_id="old-trip").one()
    recent_trip = db_session.query(models.TripSummary).filter_by(user_id=user.id, client_trip_id="recent-trip").one()
    assert old_trip.distance_meters == 1250
    assert old_trip.duration_seconds == 300
    assert old_trip.average_speed_kmh == 15
    assert old_trip.max_speed_kmh == 42
    assert old_trip.start_latitude is None and old_trip.start_longitude is None
    assert old_trip.end_latitude is None and old_trip.end_longitude is None
    assert recent_trip.start_latitude == 12 and recent_trip.end_longitude == 23
    assert db_session.query(models.TripRoutePoint).filter_by(user_id=user.id, client_trip_id="old-trip").count() == 0
    assert db_session.query(models.TripRoutePoint).filter_by(user_id=user.id, client_trip_id="recent-trip").count() == 1
    assert db_session.query(models.TripRoutePoint).filter_by(user_id=other_user.id, client_trip_id="old-trip").count() == 1
    assert counts["trip_route_points"] == 2
    assert counts["trip_coordinates_sanitized"] == 1


def test_delete_account_removes_personal_data(db_session, user_factory, circle_factory, membership_factory, monkeypatch):
    owner, member = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=member.id, role="member")
    db_session.add(models.Location(user_id=member.id, latitude=1, longitude=1))
    trip = models.TripSummary(
        user_id=member.id, client_trip_id="delete-trip-privacy",
        start_time_ms=int(datetime.now(timezone.utc).timestamp() * 1000),
        distance_meters=1250, duration_seconds=300,
        start_latitude=9.9, start_longitude=-84.0,
    )
    db_session.add(trip)
    db_session.flush()
    db_session.add_all([
        models.TripRoutePoint(
            user_id=member.id, client_trip_id=trip.client_trip_id, point_id="delete-point",
            sequence=0, recorded_at_ms=trip.start_time_ms, latitude=9.9, longitude=-84.0,
        ),
        models.SosEvent(
            user_id=member.id, circle_id=circle.id, latitude=9.9, longitude=-84.0,
            message="Eliminar con la cuenta",
        ),
        models.SyncOperation(
            user_id=member.id, operation_id="delete-sync-operation",
            operation_type="route_points",
        ),
    ])
    db_session.commit()
    monkeypatch.setattr(main.hub, "broadcast", AsyncMock())

    from app.schemas import PasswordConfirmIn
    with pytest.raises(main.HTTPException) as bad:
        asyncio.run(main.delete_my_account(PasswordConfirmIn(password="incorrecta"), db_session, member))
    assert bad.value.status_code == 400

    asyncio.run(main.delete_my_account(PasswordConfirmIn(password="contraseña-segura-123"), db_session, member))
    assert db_session.get(models.User, member.id) is None
    assert db_session.query(models.Location).filter_by(user_id=member.id).count() == 0
    assert db_session.query(models.Membership).filter_by(user_id=member.id).count() == 0
    assert db_session.query(models.TripSummary).filter_by(user_id=member.id).count() == 0
    assert db_session.query(models.TripRoutePoint).filter_by(user_id=member.id).count() == 0
    assert db_session.query(models.SosEvent).filter_by(user_id=member.id).count() == 0
    assert db_session.query(models.SyncOperation).filter_by(user_id=member.id).count() == 0


def test_owner_cannot_delete_account_until_circle_is_removed(db_session, user_factory, circle_factory, membership_factory, monkeypatch):
    owner = user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    monkeypatch.setattr(main.hub, "broadcast", AsyncMock())
    from app.schemas import PasswordConfirmIn
    with pytest.raises(main.HTTPException) as err:
        asyncio.run(main.delete_my_account(PasswordConfirmIn(password="contraseña-segura-123"), db_session, owner))
    assert err.value.status_code == 409
    asyncio.run(main.delete_circle(circle.id, db_session, owner))
    asyncio.run(main.delete_my_account(PasswordConfirmIn(password="contraseña-segura-123"), db_session, owner))
    assert db_session.get(models.User, owner.id) is None


def test_only_owner_can_delete_circle(db_session, user_factory, circle_factory, membership_factory, monkeypatch):
    owner, member = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=member.id, role="member")
    monkeypatch.setattr(main.hub, "broadcast", AsyncMock())
    with pytest.raises(main.HTTPException) as err:
        asyncio.run(main.delete_circle(circle.id, db_session, member))
    assert err.value.status_code == 403


def test_export_contains_only_own_and_non_expired_location_data(db_session, user_factory, monkeypatch):
    a, b = user_factory(), user_factory()
    monkeypatch.setattr(main.settings, "location_retention_days", 90)
    now = datetime.now(timezone.utc)
    cutoff_ms = int((now - timedelta(days=90)).timestamp() * 1000)
    old_start, recent_start = cutoff_ms - 1, cutoff_ms + 2 * 24 * 60 * 60 * 1000
    db_session.add_all([
        models.Location(user_id=a.id, latitude=1, longitude=1, recorded_at=now),
        models.Location(user_id=a.id, latitude=3, longitude=3, recorded_at=now - timedelta(days=91)),
        models.Location(user_id=b.id, latitude=2, longitude=2, recorded_at=now),
        models.TripSummary(user_id=a.id, client_trip_id="expired-export-trip",
            start_time_ms=old_start, end_time_ms=old_start + 1000, distance_meters=10,
            duration_seconds=1, start_latitude=9, start_longitude=8, end_latitude=7, end_longitude=6),
        models.TripSummary(user_id=a.id, client_trip_id="current-export-trip",
            start_time_ms=recent_start, end_time_ms=recent_start + 1000, distance_meters=20,
            duration_seconds=2, start_latitude=1, start_longitude=2, end_latitude=3, end_longitude=4),
        models.TripRoutePoint(user_id=a.id, client_trip_id="expired-export-trip",
            point_id="expired-route-point", sequence=0, recorded_at_ms=recent_start, latitude=9, longitude=8),
        models.TripRoutePoint(user_id=a.id, client_trip_id="current-export-trip",
            point_id="stale-route-point", sequence=0, recorded_at_ms=old_start, latitude=1, longitude=2),
        models.TripRoutePoint(user_id=a.id, client_trip_id="current-export-trip",
            point_id="current-route-point", sequence=1, recorded_at_ms=recent_start, latitude=3, longitude=4),
    ])
    old_sos = models.SosEvent(
        user_id=a.id, circle_id=None, latitude=1.0, longitude=2.0,
        message="SOS exportable", created_at=now - timedelta(days=400),
    )
    db_session.add(old_sos)
    db_session.commit()

    data = main.export_my_data(db_session, a)
    assert data["profile"]["email"] == a.email
    assert len(data["locations"]) == 1 and data["locations"][0]["latitude"] == 1
    trips = {trip["client_trip_id"]: trip for trip in data["trips"]}
    assert trips["expired-export-trip"]["start_latitude"] is None
    assert trips["expired-export-trip"]["route_points"] == []
    assert [event["id"] for event in data["sos_events"]] == [old_sos.id]
    assert [p["point_id"] for p in trips["current-export-trip"]["route_points"]] == ["current-route-point"]


def test_auth_code_hash_is_keyed_and_not_plain_sha256(monkeypatch):
    import hashlib
    from app import main

    code = "042731"
    monkeypatch.setattr(main.settings, "jwt_secret", "first-secret-for-test")
    first = main.auth_code_hash(code, user_id=1, purpose="reset_password")
    assert first != hashlib.sha256(code.encode("utf-8")).hexdigest()

    monkeypatch.setattr(main.settings, "jwt_secret", "second-secret-for-test")
    second = main.auth_code_hash(code, user_id=1, purpose="reset_password")
    assert second != first

    monkeypatch.setattr(main.settings, "jwt_secret", "first-secret-for-test")
    same_code_other_user = main.auth_code_hash(code, user_id=2, purpose="reset_password")
    same_code_other_purpose = main.auth_code_hash(code, user_id=1, purpose="verify_email")
    assert same_code_other_user != first
    assert same_code_other_purpose != first


def test_account_deletion_holds_session_lock_through_revocation(
    db_session, user_factory, circle_factory, membership_factory, monkeypatch
):
    owner, member = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=member.id, role="member")
    states = []

    async def observe_disconnect(circle_id, user_id):
        states.append(main._user_session_lock(user_id).locked())

    monkeypatch.setattr(main.hub, "disconnect_user", observe_disconnect)
    from app.schemas import PasswordConfirmIn
    asyncio.run(main.delete_my_account(
        PasswordConfirmIn(password="contraseña-segura-123"), db_session, member
    ))
    assert states == [True]



def test_websocket_handshake_rate_limit_is_per_ip(monkeypatch):
    monkeypatch.setattr("app.ratelimit.settings.rate_limit_enabled", True)
    limiter.reset()
    assert all(allow_websocket_handshake("192.0.2.10") for _ in range(30))
    assert allow_websocket_handshake("192.0.2.10") is False
    assert allow_websocket_handshake("192.0.2.11") is True
    limiter.reset()


def test_rate_limiter_enforces_hard_key_capacity_and_fails_closed():
    limiter = RateLimiter(max_keys=2)
    assert limiter.allow("auth:192.0.2.1", 2)
    assert limiter.allow("auth:192.0.2.2", 2)
    assert limiter.allow("auth:192.0.2.3", 2) is False
    assert len(limiter._hits) == 2
    # Existing keys remain usable even while new keys are refused.
    assert limiter.allow("auth:192.0.2.1", 2) is True
    assert len(limiter._hits) <= limiter.max_keys


def test_rate_limiter_reclaims_expired_keys_before_refusing_new_keys():
    limiter = RateLimiter(max_keys=1)
    assert limiter.allow("auth:192.0.2.1", 1, window_seconds=0.0)
    assert limiter.allow("auth:192.0.2.2", 1, window_seconds=0.0)
    assert len(limiter._hits) == 1


def test_trusted_proxy_allowlist_requires_explicit_ip_or_cidr():
    Settings(
        environment="production",
        jwt_secret="x" * 40,
        maintenance_interval_minutes=60,
        rate_limit_enabled=True,
        trusted_proxy_ips="127.0.0.1,172.20.0.5/32",
    )
    for invalid in ("*", "127.0.0.1,*", "", "proxy.internal", "not-an-ip"):
        with pytest.raises(ValidationError):
            Settings(
                environment="production",
                jwt_secret="x" * 40,
                maintenance_interval_minutes=60,
                rate_limit_enabled=True,
                trusted_proxy_ips=invalid,
            )

import asyncio
from datetime import datetime, timedelta, timezone
from unittest.mock import AsyncMock

import pytest
from pydantic import ValidationError

from app import main, models
from app.config import Settings, DEFAULT_JWT_SECRET
from app.maintenance import purge_expired
from app.ratelimit import RateLimiter


def test_production_requires_real_jwt_secret():
    with pytest.raises(ValidationError):
        Settings(environment="production", jwt_secret=DEFAULT_JWT_SECRET)
    with pytest.raises(ValidationError):
        Settings(environment="production", jwt_secret="corto")
    Settings(environment="production", jwt_secret="x" * 40)
    Settings(environment="development")  # el valor por defecto solo se tolera en desarrollo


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
    db_session.commit()
    counts = purge_expired(db_session)
    assert counts["locations"] == 1 and counts["refresh_sessions"] == 1
    assert db_session.query(models.Location).count() == 1


def test_delete_account_removes_personal_data(db_session, user_factory, circle_factory, membership_factory, monkeypatch):
    owner, member = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=member.id, role="member")
    db_session.add(models.Location(user_id=member.id, latitude=1, longitude=1))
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


def test_export_contains_only_own_data(db_session, user_factory):
    a, b = user_factory(), user_factory()
    db_session.add_all([models.Location(user_id=a.id, latitude=1, longitude=1),
                        models.Location(user_id=b.id, latitude=2, longitude=2)])
    db_session.commit()
    data = main.export_my_data(db_session, a)
    assert data["profile"]["email"] == a.email
    assert len(data["locations"]) == 1 and data["locations"][0]["latitude"] == 1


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

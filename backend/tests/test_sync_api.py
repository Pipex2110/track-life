"""Pruebas HTTP de /sync, viajes y rutas (requieren httpx: ver requirements-dev.txt)."""
from datetime import datetime, timedelta, timezone

from app import models

RECENT_TRIP_START_MS = int((datetime.now(timezone.utc) - timedelta(days=30)).timestamp() * 1000)

TRIP = {
    "client_trip_id": "android-trip-1",
    "start_time_ms": RECENT_TRIP_START_MS,   # > 2^31: antes fallaba con columnas Integer
    "end_time_ms": RECENT_TRIP_START_MS + 600_000,
    "distance_meters": 5200.0,
    "duration_seconds": 600,
    "average_speed_kmh": 31.2,
    "max_speed_kmh": 58.0,
}


def point(i, activity="En vehículo"):
    return {"point_id": str(100 + i), "sequence": i, "recorded_at_ms": RECENT_TRIP_START_MS + i * 1000,
            "latitude": 9.93, "longitude": -84.08, "accuracy_m": 5.0, "speed_kmh": 30.0, "activity": activity}


def op(op_id, kind, payload):
    return {"operation_id": op_id, "type": kind, "payload": payload}


def test_trip_with_millisecond_timestamps_round_trips(client, user_factory, auth_headers):
    user = user_factory()
    r = client.post("/sync", json={"operations": [op("trip-op-0001", "trip_summary", TRIP)]}, headers=auth_headers(user))
    assert r.status_code == 200 and r.json()["rejected"] == []
    trips = client.get("/trips/me", headers=auth_headers(user)).json()
    assert trips[0]["start_time_ms"] == TRIP["start_time_ms"]


def test_route_requires_trip_summary_and_is_retryable(client, user_factory, auth_headers):
    user = user_factory()
    batch = {"client_trip_id": TRIP["client_trip_id"], "points": [point(0), point(1)]}
    r = client.post("/sync", json={"operations": [op("route-op-0001", "route_points", batch)]}, headers=auth_headers(user))
    rejected = r.json()["rejected"]
    assert len(rejected) == 1 and rejected[0]["retryable"] is True


def test_route_batches_are_stored_in_order_and_deduplicated(client, user_factory, auth_headers):
    user = user_factory()
    h = auth_headers(user)
    first = {"client_trip_id": TRIP["client_trip_id"], "points": [point(0), point(1)]}
    second = {"client_trip_id": TRIP["client_trip_id"], "points": [point(1), point(2)]}  # point 1 repetido
    r = client.post("/sync", json={"operations": [
        op("trip-op-0001", "trip_summary", TRIP),
        op("route-op-0001", "route_points", first),
        op("route-op-0002", "route_points", second),
        op("route-op-0001", "route_points", first),  # reintento idéntico
    ]}, headers=h)
    body = r.json()
    assert body["rejected"] == []
    assert body["accepted"][-1]["duplicate"] is True
    route = client.get(f"/trips/{TRIP['client_trip_id']}/route", headers=h).json()
    assert [p["sequence"] for p in route] == [0, 1, 2]


def test_route_batches_deduplicate_repeated_point_ids_within_same_batch(client, user_factory, auth_headers):
    user = user_factory()
    headers = auth_headers(user)
    repeated = point(0)
    batch = {"client_trip_id": TRIP["client_trip_id"], "points": [repeated, repeated]}
    response = client.post("/sync", json={"operations": [
        op("trip-op-0001", "trip_summary", TRIP),
        op("route-op-0001", "route_points", batch),
    ]}, headers=headers)

    assert response.status_code == 200
    assert response.json()["rejected"] == []
    route = client.get(f"/trips/{TRIP['client_trip_id']}/route", headers=headers).json()
    assert len(route) == 1
    assert route[0]["point_id"] == repeated["point_id"]


def test_expired_trip_keeps_statistics_but_rejects_and_hides_gps(client, db_session, user_factory, auth_headers):
    user = user_factory()
    headers = auth_headers(user)
    expired_start_ms = int((datetime.now(timezone.utc) - timedelta(days=120)).timestamp() * 1000)
    expired_trip = {
        **TRIP,
        "client_trip_id": "expired-trip-retention",
        "start_time_ms": expired_start_ms,
        "end_time_ms": expired_start_ms + 600_000,
        "start_latitude": 9.9, "start_longitude": -84.1,
        "end_latitude": 9.8, "end_longitude": -84.2,
    }
    summary = client.post("/sync", json={"operations": [
        op("expired-trip-summary-01", "trip_summary", expired_trip)
    ]}, headers=headers)
    assert summary.json()["rejected"] == []
    stored = db_session.query(models.TripSummary).filter_by(
        user_id=user.id, client_trip_id="expired-trip-retention"
    ).one()
    assert stored.distance_meters == TRIP["distance_meters"]
    assert stored.start_latitude is None and stored.start_longitude is None
    assert stored.end_latitude is None and stored.end_longitude is None

    batch = {"client_trip_id": "expired-trip-retention", "points": [point(0)]}
    route_sync = client.post("/sync", json={"operations": [
        op("expired-trip-route-01", "route_points", batch)
    ]}, headers=headers)
    assert len(route_sync.json()["rejected"]) == 1
    assert route_sync.json()["rejected"][0]["retryable"] is False
    assert client.get("/trips/expired-trip-retention/route", headers=headers).json() == []


def test_route_sync_rejects_individually_expired_points(client, user_factory, auth_headers):
    user = user_factory()
    headers = auth_headers(user)
    client.post("/sync", json={"operations": [
        op("recent-trip-summary-01", "trip_summary", TRIP)
    ]}, headers=headers)
    stale_point = {
        **point(0),
        "recorded_at_ms": int((datetime.now(timezone.utc) - timedelta(days=91)).timestamp() * 1000),
    }
    response = client.post("/sync", json={"operations": [
        op("recent-trip-route-stale-01", "route_points", {
            "client_trip_id": TRIP["client_trip_id"], "points": [stale_point]
        })
    ]}, headers=headers)
    assert len(response.json()["rejected"]) == 1
    assert response.json()["rejected"][0]["retryable"] is False
    assert client.get(f"/trips/{TRIP['client_trip_id']}/route", headers=headers).json() == []


def test_location_sync_rejects_expired_gps_even_with_sharing_enabled(
    client, db_session, user_factory, circle_factory, membership_factory, auth_headers
):
    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership_factory(circle_id=circle.id, user_id=user.id, role="owner", sharing_enabled=True)
    stale_location = {
        "latitude": 9.9, "longitude": -84.1, "activity": "A pie",
        "recorded_at": (datetime.now(timezone.utc) - timedelta(days=91)).isoformat(),
    }
    response = client.post("/sync", json={"operations": [
        op("expired-location-0001", "location", stale_location)
    ]}, headers=auth_headers(user))
    assert len(response.json()["rejected"]) == 1
    assert "retención" in response.json()["rejected"][0]["reason"]
    assert db_session.query(models.Location).filter_by(user_id=user.id).count() == 0


def test_route_is_private_to_owner(client, user_factory, auth_headers):
    owner, other = user_factory(), user_factory()
    client.post("/sync", json={"operations": [op("trip-op-0001", "trip_summary", TRIP)]}, headers=auth_headers(owner))
    r = client.get(f"/trips/{TRIP['client_trip_id']}/route", headers=auth_headers(other))
    assert r.status_code == 404


def test_route_rejects_android_enum_names(client, user_factory, auth_headers):
    """El cliente debe enviar 'A pie' / 'En vehículo', no ON_FOOT / IN_VEHICLE."""
    user = user_factory()
    h = auth_headers(user)
    bad = {"client_trip_id": TRIP["client_trip_id"], "points": [point(0, activity="IN_VEHICLE")]}
    r = client.post("/sync", json={"operations": [
        op("trip-op-0001", "trip_summary", TRIP), op("route-op-0001", "route_points", bad)]}, headers=h)
    assert len(r.json()["rejected"]) == 1


def test_location_sync_requires_sharing_consent(client, user_factory, circle_factory, membership_factory, auth_headers):
    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership_factory(circle_id=circle.id, user_id=user.id, role="owner", sharing_enabled=False)
    loc = {"latitude": 9.9, "longitude": -84.1, "activity": "A pie"}
    r = client.post("/sync", json={"operations": [op("loc-op-00001", "location", loc)]}, headers=auth_headers(user))
    assert len(r.json()["rejected"]) == 1
    assert r.json()["rejected"][0].get("retryable") is None


def test_sos_outbox_creates_event_and_is_idempotent(client, db_session, user_factory, circle_factory, membership_factory, auth_headers):
    user = user_factory()
    recipient = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership_factory(circle_id=circle.id, user_id=user.id, role="owner", sharing_enabled=True)
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    h = auth_headers(user)
    operation = op("sos-op-000001", "sos", {
        "circle_id": circle.id, "latitude": 9.93, "longitude": -84.08,
        "message": "Necesito ayuda"
    })

    first = client.post("/sync", json={"operations": [operation]}, headers=h)
    assert first.status_code == 200
    assert first.json()["accepted"] == [{"operation_id": "sos-op-000001", "duplicate": False}]

    second = client.post("/sync", json={"operations": [operation]}, headers=h)
    assert second.status_code == 200
    assert second.json()["accepted"] == [{"operation_id": "sos-op-000001", "duplicate": True}]

    events = client.get(f"/sos?circle_id={circle.id}", headers=h).json()
    assert len(events) == 1
    assert events[0]["message"] == "Necesito ayuda"
    assert events[0]["latitude"] == 9.93
    # Notification rows are committed atomically with the SOS, one per other member.
    assert events[0]["notification_recipients"] == 1


def test_sos_outbox_requires_circle_membership(client, user_factory, circle_factory, auth_headers):
    user, owner = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    operation = op("sos-op-000002", "sos", {"circle_id": circle.id, "message": "Ayuda"})
    response = client.post("/sync", json={"operations": [operation]}, headers=auth_headers(user))
    assert response.status_code == 200
    assert response.json()["accepted"] == []
    assert len(response.json()["rejected"]) == 1


def test_sync_rejects_unknown_operation_types(client, user_factory, auth_headers):
    user = user_factory()
    response = client.post("/sync", json={"operations": [op("unknown-op-0001", "delete_everything", {})]},
                           headers=auth_headers(user))
    assert response.status_code == 200
    assert response.json()["accepted"] == []
    assert response.json()["rejected"][0]["operation_id"] == "unknown-op-0001"


def test_sos_outbox_rejects_incomplete_coordinates(client, user_factory, auth_headers):
    user = user_factory()
    operation = op("sos-op-000003", "sos", {"latitude": 9.93, "message": "Ayuda"})
    response = client.post("/sync", json={"operations": [operation]}, headers=auth_headers(user))
    assert response.status_code == 200
    assert response.json()["accepted"] == []
    assert response.json()["rejected"][0]["operation_id"] == "sos-op-000003"

def test_direct_location_endpoint_rejects_expired_gps(client, db_session, user_factory, circle_factory, membership_factory, auth_headers):
    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership_factory(circle_id=circle.id, user_id=user.id, role="owner", sharing_enabled=True)
    stale_location = {
        "latitude": 9.9,
        "longitude": -84.1,
        "activity": "A pie",
        "recorded_at": (datetime.now(timezone.utc) - timedelta(days=91)).isoformat(),
    }

    response = client.post("/locations", json=stale_location, headers=auth_headers(user))

    assert response.status_code == 422
    assert "retención GPS" in response.json()["detail"]
    assert db_session.query(models.Location).filter_by(user_id=user.id).count() == 0

def test_trip_list_hides_expired_coordinates_but_keeps_metrics(client, db_session, user_factory, auth_headers):
    user = user_factory()
    expired_start_ms = int((datetime.now(timezone.utc) - timedelta(days=120)).timestamp() * 1000)
    db_session.add(models.TripSummary(
        user_id=user.id,
        client_trip_id="legacy-expired-trip",
        start_time_ms=expired_start_ms,
        end_time_ms=expired_start_ms + 600_000,
        distance_meters=5200.0,
        duration_seconds=600,
        average_speed_kmh=31.2,
        max_speed_kmh=58.0,
        start_latitude=9.9,
        start_longitude=-84.1,
        end_latitude=9.8,
        end_longitude=-84.2,
    ))
    db_session.commit()

    response = client.get("/trips/me", headers=auth_headers(user))

    assert response.status_code == 200
    trip = next(item for item in response.json() if item["client_trip_id"] == "legacy-expired-trip")
    assert trip["distance_meters"] == 5200.0
    assert trip["duration_seconds"] == 600
    assert trip["average_speed_kmh"] == 31.2
    assert trip["max_speed_kmh"] == 58.0
    assert trip["start_latitude"] is None and trip["start_longitude"] is None
    assert trip["end_latitude"] is None and trip["end_longitude"] is None

def test_circle_locations_hide_expired_gps_even_before_maintenance(
    client, db_session, user_factory, circle_factory, membership_factory, auth_headers
):
    owner, member = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner", sharing_enabled=True)
    membership_factory(circle_id=circle.id, user_id=member.id, role="member", sharing_enabled=True)
    db_session.add(models.Location(
        user_id=member.id,
        latitude=9.9,
        longitude=-84.1,
        activity="A pie",
        recorded_at=datetime.now(timezone.utc) - timedelta(days=91),
    ))
    db_session.commit()

    response = client.get(
        f"/circles/{circle.id}/members/locations",
        headers=auth_headers(owner),
    )

    assert response.status_code == 200
    assert response.json() == []


def test_location_sync_rejects_gps_timestamp_too_far_in_future(client, user_factory, circle_factory, membership_factory, auth_headers):
    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership_factory(circle_id=circle.id, user_id=user.id, role="owner", sharing_enabled=True)
    future_location = {
        "latitude": 9.9, "longitude": -84.1, "activity": "A pie",
        "recorded_at": (datetime.now(timezone.utc) + timedelta(minutes=10)).isoformat(),
    }
    response = client.post("/sync", json={"operations": [
        op("future-location-0001", "location", future_location)
    ]}, headers=auth_headers(user))

    assert response.status_code == 200
    assert len(response.json()["rejected"]) == 1
    assert "Datos de ubicación inválidos" in response.json()["rejected"][0]["reason"]


def test_direct_location_rejects_gps_timestamp_too_far_in_future(client, user_factory, circle_factory, membership_factory, auth_headers):
    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership_factory(circle_id=circle.id, user_id=user.id, role="owner", sharing_enabled=True)
    future_location = {
        "latitude": 9.9, "longitude": -84.1, "activity": "A pie",
        "recorded_at": (datetime.now(timezone.utc) + timedelta(minutes=10)).isoformat(),
    }
    response = client.post("/locations", json=future_location, headers=auth_headers(user))

    assert response.status_code == 422
    assert "5 minutos en el futuro" in str(response.json()["detail"])

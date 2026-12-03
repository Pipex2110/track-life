"""Pruebas adversariales de aislamiento multiusuario, ubicación y tickets WS."""
from datetime import datetime, timezone

from app import models


def _location(lat=9.93, lon=-84.08):
    return {"latitude": lat, "longitude": lon, "activity": "A pie"}


def _op(operation_id, payload):
    return {"operation_id": operation_id, "type": "location", "payload": payload}


def test_circle_locations_are_scoped_to_members_and_sharing_consent(
    client, db_session, user_factory, circle_factory, membership_factory, auth_headers
):
    owner, member, outsider = user_factory(), user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner", sharing_enabled=True)
    membership_factory(circle_id=circle.id, user_id=member.id, role="member", sharing_enabled=True)
    db_session.add_all([
        models.Location(user_id=owner.id, latitude=9.9, longitude=-84.1),
        models.Location(user_id=member.id, latitude=9.8, longitude=-84.2),
    ])
    db_session.commit()
    visible = client.get(f"/circles/{circle.id}/members/locations", headers=auth_headers(owner))
    assert visible.status_code == 200
    assert {row["user_id"] for row in visible.json()} == {owner.id, member.id}
    denied = client.get(f"/circles/{circle.id}/members/locations", headers=auth_headers(outsider))
    assert denied.status_code == 404


def test_revoked_sharing_hides_previously_saved_location(
    client, db_session, user_factory, circle_factory, membership_factory, auth_headers
):
    owner, member = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership = membership_factory(circle_id=circle.id, user_id=member.id, role="member", sharing_enabled=True)
    db_session.add(models.Location(user_id=member.id, latitude=9.91, longitude=-84.09))
    db_session.commit()
    before = client.get(f"/circles/{circle.id}/members/locations", headers=auth_headers(owner))
    assert any(row["user_id"] == member.id for row in before.json())
    membership.sharing_enabled = False
    db_session.commit()
    after = client.get(f"/circles/{circle.id}/members/locations", headers=auth_headers(owner))
    assert all(row["user_id"] != member.id for row in after.json())
    assert db_session.query(models.Location).filter_by(user_id=member.id).count() == 1


def test_sync_operation_ids_are_namespaced_per_user(
    client, db_session, user_factory, circle_factory, membership_factory, auth_headers
):
    first, second = user_factory(), user_factory()
    for user in (first, second):
        circle = circle_factory(owner_id=user.id)
        membership_factory(circle_id=circle.id, user_id=user.id, role="owner", sharing_enabled=True)
    operation_id = "shared-op-0001"
    a = client.post("/sync", json={"operations": [_op(operation_id, _location())]}, headers=auth_headers(first))
    b = client.post("/sync", json={"operations": [_op(operation_id, _location(9.8, -84.2))]}, headers=auth_headers(second))
    assert a.status_code == b.status_code == 200
    assert a.json()["accepted"][0]["duplicate"] is False
    assert b.json()["accepted"][0]["duplicate"] is False
    assert db_session.query(models.SyncOperation).filter_by(operation_id=operation_id).count() == 2
    assert db_session.query(models.Location).count() == 2


def test_replayed_sync_location_operation_is_idempotent(
    client, db_session, user_factory, circle_factory, membership_factory, auth_headers
):
    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership_factory(circle_id=circle.id, user_id=user.id, role="owner", sharing_enabled=True)
    headers = auth_headers(user)
    operation = _op("location-op-0001", _location())
    first = client.post("/sync", json={"operations": [operation]}, headers=headers)
    retry = client.post("/sync", json={"operations": [operation]}, headers=headers)
    assert first.json()["accepted"][0]["duplicate"] is False
    assert retry.json()["accepted"][0]["duplicate"] is True
    assert db_session.query(models.Location).filter_by(user_id=user.id).count() == 1
    assert db_session.query(models.SyncOperation).filter_by(user_id=user.id, operation_id="location-op-0001").count() == 1


def test_websocket_ticket_requires_membership_and_persists_only_hash(
    client, db_session, user_factory, circle_factory, membership_factory, auth_headers
):
    owner, outsider = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    denied = client.post(f"/ws/tickets?circle_id={circle.id}", headers=auth_headers(outsider))
    assert denied.status_code == 404
    issued = client.post(f"/ws/tickets?circle_id={circle.id}", headers=auth_headers(owner))
    assert issued.status_code == 200
    body = issued.json()
    assert body["expires_in"] == 60
    row = db_session.query(models.SocketTicket).filter_by(user_id=owner.id, circle_id=circle.id).one()
    assert row.ticket_hash != body["ticket"]
    assert len(row.ticket_hash) == 64
    assert row.used_at is None
    assert row.expires_at.replace(tzinfo=timezone.utc) > datetime.now(timezone.utc)

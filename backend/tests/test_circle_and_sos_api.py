from unittest.mock import AsyncMock


def _circle_with_members(circle_factory, membership_factory, user_factory):
    owner = user_factory()
    member = user_factory()
    outsider = user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=member.id, role="member")
    return owner, member, outsider, circle


def test_sos_creation_requires_circle_membership(client, user_factory, circle_factory,
                                                 membership_factory, auth_headers):
    owner, member, outsider, circle = _circle_with_members(
        circle_factory, membership_factory, user_factory
    )
    response = client.post(
        "/sos", headers=auth_headers(outsider),
        json={"circle_id": circle.id, "message": "Necesito ayuda"},
    )
    assert response.status_code == 404

    allowed = client.post(
        "/sos", headers=auth_headers(member),
        json={"circle_id": circle.id, "message": "Necesito ayuda"},
    )
    assert allowed.status_code == 201
    assert allowed.json()["status"] == "active"


def test_only_sender_or_circle_admin_can_resolve_sos(client, db_session, user_factory,
                                                     circle_factory, membership_factory,
                                                     auth_headers, monkeypatch):
    owner, member, outsider, circle = _circle_with_members(
        circle_factory, membership_factory, user_factory
    )
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post(
        "/sos", headers=auth_headers(member),
        json={"circle_id": circle.id, "message": "Ayuda"},
    )
    assert created.status_code == 201
    event_id = created.json()["id"]

    forbidden = client.patch(
        f"/sos/{event_id}", headers=auth_headers(user_factory()),
        json={"status": "resolved"},
    )
    assert forbidden.status_code == 404

    # A regular circle member other than the sender cannot resolve another member's SOS.
    other_member = user_factory()
    membership_factory(circle_id=circle.id, user_id=other_member.id, role="member")
    denied = client.patch(
        f"/sos/{event_id}", headers=auth_headers(other_member),
        json={"status": "resolved"},
    )
    assert denied.status_code == 403

    resolved = client.patch(
        f"/sos/{event_id}", headers=auth_headers(owner),
        json={"status": "resolved"},
    )
    assert resolved.status_code == 200
    assert resolved.json()["status"] == "resolved"
    from app.models import SosNotificationDelivery
    delivery = db_session.query(SosNotificationDelivery).filter_by(event_id=event_id, recipient_user_id=owner.id).one()
    assert delivery.status == "cancelled"


def test_sos_list_is_private_to_circle_members(client, user_factory,
                                               circle_factory, membership_factory,
                                               auth_headers, monkeypatch):
    owner, member, outsider, circle = _circle_with_members(
        circle_factory, membership_factory, user_factory
    )
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post(
        "/sos", headers=auth_headers(member),
        json={"circle_id": circle.id, "message": "Prueba"},
    )
    assert created.status_code == 201

    visible = client.get(f"/sos?circle_id={circle.id}", headers=auth_headers(owner))
    assert visible.status_code == 200
    assert len(visible.json()) == 1

    hidden = client.get(f"/sos?circle_id={circle.id}", headers=auth_headers(outsider))
    assert hidden.status_code == 404


def test_invite_is_single_use_and_join_defaults_to_private(client, user_factory,
                                                           circle_factory,
                                                           membership_factory,
                                                           auth_headers):
    owner = user_factory()
    joining_user = user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")

    invite = client.post(
        f"/circles/{circle.id}/invites", headers=auth_headers(owner)
    )
    assert invite.status_code == 200
    code = invite.json()["code"]

    joined = client.post(f"/circles/join/{code}", headers=auth_headers(joining_user))
    assert joined.status_code == 200
    assert joined.json() == {"circle_id": circle.id, "joined": True}

    circles = client.get("/circles", headers=auth_headers(joining_user))
    assert circles.status_code == 200
    assert circles.json()[0]["sharing_enabled"] is False

    replay = client.post(f"/circles/join/{code}", headers=auth_headers(user_factory()))
    assert replay.status_code == 404


def test_regular_member_cannot_create_circle_invites(client, user_factory,
                                                     circle_factory,
                                                     membership_factory,
                                                     auth_headers):
    owner = user_factory()
    member = user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=member.id, role="member")

    response = client.post(
        f"/circles/{circle.id}/invites", headers=auth_headers(member)
    )
    assert response.status_code == 403


def test_removing_member_revokes_existing_realtime_connections(
    client, user_factory, circle_factory, membership_factory, auth_headers, monkeypatch
):
    owner, member, _, circle = _circle_with_members(circle_factory, membership_factory, user_factory)
    disconnect = AsyncMock()
    monkeypatch.setattr("app.main.hub.disconnect_user", disconnect)
    response = client.delete(
        f"/circles/{circle.id}/members/{member.id}", headers=auth_headers(owner)
    )
    assert response.status_code == 204
    disconnect.assert_awaited_once_with(circle.id, member.id)


def test_leaving_circle_revokes_callers_realtime_connections(
    client, user_factory, circle_factory, membership_factory, auth_headers, monkeypatch
):
    owner, member, _, circle = _circle_with_members(circle_factory, membership_factory, user_factory)
    disconnect = AsyncMock()
    monkeypatch.setattr("app.main.hub.disconnect_user", disconnect)
    response = client.delete(f"/circles/{circle.id}/leave", headers=auth_headers(member))
    assert response.status_code == 204
    disconnect.assert_awaited_once_with(circle.id, member.id)


def test_sos_persists_delivery_for_each_recipient_and_acknowledges(client, db_session, user_factory, circle_factory, membership_factory, auth_headers, monkeypatch):
    owner, sender, recipient, circle = _circle_with_members(circle_factory, membership_factory, user_factory)
    # The helper above adds owner + member; add a third authorized recipient.
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post("/sos", headers=auth_headers(sender),
                          json={"circle_id": circle.id, "message": "Emergencia"})
    assert created.status_code == 201
    assert created.json()["notification_recipients"] == 2
    rows = db_session.query(__import__("app.models", fromlist=["SosNotificationDelivery"]).SosNotificationDelivery).filter_by(event_id=created.json()["id"]).all()
    assert {row.recipient_user_id for row in rows} == {owner.id, recipient.id}
    assert all(row.status == "pending" for row in rows)

    ack = client.post(f"/sos/{created.json()['id']}/ack", headers=auth_headers(recipient))
    assert ack.status_code == 200
    assert ack.json()["status"] == "acknowledged"
    assert client.post(f"/sos/{created.json()['id']}/ack", headers=auth_headers(sender)).status_code == 403


def test_sos_ack_is_private_to_circle_members(client, user_factory, circle_factory, membership_factory, auth_headers, monkeypatch):
    sender, recipient, outsider = user_factory(), user_factory(), user_factory()
    circle = circle_factory(owner_id=sender.id)
    membership_factory(circle_id=circle.id, user_id=sender.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post("/sos", headers=auth_headers(sender), json={"circle_id":circle.id,"message":"Ayuda"})
    assert created.status_code == 201
    assert client.post(f"/sos/{created.json()['id']}/ack", headers=auth_headers(outsider)).status_code == 404


def test_sos_outbox_marks_fcm_acceptance_and_keeps_retryable_failure(client, db_session, user_factory, circle_factory, membership_factory, auth_headers, monkeypatch):
    from app import models, main
    sender, recipient = user_factory(), user_factory()
    circle = circle_factory(owner_id=sender.id)
    membership_factory(circle_id=circle.id, user_id=sender.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    db_session.add(models.DeviceToken(user_id=recipient.id, token="valid-fcm-token-for-test", platform="android"))
    db_session.commit()
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post("/sos", headers=auth_headers(sender), json={"circle_id":circle.id,"message":"Ayuda"})
    assert created.status_code == 201
    monkeypatch.setattr("app.main.send_fcm", lambda *args, **kwargs: (1, []))
    assert main._process_sos_notification_outbox() == 1
    row = db_session.query(models.SosNotificationDelivery).filter_by(event_id=created.json()["id"], recipient_user_id=recipient.id).one()
    assert row.status == "sent"
    assert row.sent_at is not None


def test_sos_outbox_retries_when_fcm_does_not_accept_message(client, db_session, user_factory, circle_factory, membership_factory, auth_headers, monkeypatch):
    from app import models, main
    sender, recipient = user_factory(), user_factory()
    circle = circle_factory(owner_id=sender.id)
    membership_factory(circle_id=circle.id, user_id=sender.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    db_session.add(models.DeviceToken(user_id=recipient.id, token="valid-fcm-token-for-test", platform="android"))
    db_session.commit()
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post("/sos", headers=auth_headers(sender), json={"circle_id":circle.id,"message":"Ayuda"})
    monkeypatch.setattr("app.main.send_fcm", lambda *args, **kwargs: (0, []))
    assert main._process_sos_notification_outbox() == 0
    row = db_session.query(models.SosNotificationDelivery).filter_by(event_id=created.json()["id"], recipient_user_id=recipient.id).one()
    assert row.status == "pending"
    assert row.attempts == 1
    assert row.last_error


def test_sos_outbox_retries_provider_accepted_but_unacknowledged_delivery(client, db_session, user_factory, circle_factory, membership_factory, auth_headers, monkeypatch):
    from datetime import datetime, timedelta, timezone
    from app import models, main
    sender, recipient = user_factory(), user_factory()
    circle = circle_factory(owner_id=sender.id)
    membership_factory(circle_id=circle.id, user_id=sender.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    db_session.add(models.DeviceToken(user_id=recipient.id, token="fcm-token-retry", platform="android"))
    db_session.commit()
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post("/sos", headers=auth_headers(sender), json={"circle_id":circle.id,"message":"Ayuda"})
    calls = []
    monkeypatch.setattr("app.main.send_fcm", lambda *args, **kwargs: (calls.append(1) or 1, []))
    assert main._process_sos_notification_outbox() == 1
    row = db_session.query(models.SosNotificationDelivery).filter_by(event_id=created.json()["id"], recipient_user_id=recipient.id).one()
    row.next_attempt_at = datetime.now(timezone.utc) - timedelta(seconds=1)
    db_session.commit()
    assert main._process_sos_notification_outbox() == 1
    assert len(calls) == 2
    assert row.status == "sent" and row.attempts == 2
    ack = client.post(f"/sos/{created.json()['id']}/ack", headers=auth_headers(recipient))
    assert ack.status_code == 200
    row.next_attempt_at = datetime.now(timezone.utc) - timedelta(seconds=1)
    db_session.commit()
    assert main._process_sos_notification_outbox() == 0
    assert len(calls) == 2


def test_sos_outbox_reclaims_expired_processing_lease(client, db_session, user_factory, circle_factory, membership_factory, auth_headers, monkeypatch):
    from datetime import datetime, timedelta, timezone
    from app import models, main
    sender, recipient = user_factory(), user_factory()
    circle = circle_factory(owner_id=sender.id)
    membership_factory(circle_id=circle.id, user_id=sender.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    db_session.add(models.DeviceToken(user_id=recipient.id, token="fcm-token-lease", platform="android"))
    db_session.commit()
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post("/sos", headers=auth_headers(sender), json={"circle_id":circle.id,"message":"Ayuda"})
    row = db_session.query(models.SosNotificationDelivery).filter_by(event_id=created.json()["id"], recipient_user_id=recipient.id).one()
    row.status = "processing"
    row.claimed_at = datetime.now(timezone.utc) - timedelta(minutes=3)
    db_session.commit()
    monkeypatch.setattr("app.main.send_fcm", lambda *args, **kwargs: (1, []))
    assert main._process_sos_notification_outbox() == 1
    assert row.status == "sent"
    assert row.claimed_at is None


def test_sos_outbox_stale_worker_cannot_overwrite_reclaimed_delivery(
    client, db_session, user_factory, circle_factory, membership_factory,
    auth_headers, monkeypatch,
):
    """A worker whose fencing token was replaced cannot persist its FCM result."""
    from datetime import datetime, timezone
    import pytest
    from app import main, models
    from app.db import engine

    if engine.dialect.name != "postgresql":
        pytest.skip("La prueba de takeover requiere sesiones PostgreSQL independientes")

    sender, recipient = user_factory(), user_factory()
    circle = circle_factory(owner_id=sender.id)
    membership_factory(circle_id=circle.id, user_id=sender.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    db_session.add(models.DeviceToken(
        user_id=recipient.id, token="fcm-token-stale-worker", platform="android"
    ))
    db_session.commit()
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post(
        "/sos", headers=auth_headers(sender),
        json={"circle_id": circle.id, "message": "Prueba de fencing"},
    )
    assert created.status_code == 201

    replacement_token = "replacement-worker-claim"

    def provider_accepts_after_lease_takeover(*args, **kwargs):
        # Simulate a second worker reclaiming the expired lease while the first
        # worker is blocked inside the external provider call.
        with main.SessionLocal() as takeover_db:
            row = takeover_db.query(models.SosNotificationDelivery).filter_by(
                event_id=created.json()["id"], recipient_user_id=recipient.id
            ).one()
            row.status = "processing"
            row.claimed_at = datetime.now(timezone.utc)
            row.claim_token = replacement_token
            takeover_db.commit()
        return 1, []

    monkeypatch.setattr("app.main.send_fcm", provider_accepts_after_lease_takeover)
    assert main._process_sos_notification_outbox() == 0

    row = db_session.query(models.SosNotificationDelivery).filter_by(
        event_id=created.json()["id"], recipient_user_id=recipient.id
    ).one()
    db_session.refresh(row)
    assert row.status == "processing"
    assert row.claim_token == replacement_token
    assert row.sent_at is None
    assert row.attempts == 0


def test_sos_outbox_postgres_workers_do_not_send_same_active_claim(
    client, db_session, user_factory, circle_factory, membership_factory,
    auth_headers, monkeypatch,
):
    """Exercise SKIP LOCKED/lease behavior with independent PostgreSQL sessions."""
    from concurrent.futures import ThreadPoolExecutor
    from threading import Event
    import pytest
    from app import main, models
    from app.db import engine

    if engine.dialect.name != "postgresql":
        pytest.skip("La prueba concurrente requiere PostgreSQL real")

    sender, recipient = user_factory(), user_factory()
    circle = circle_factory(owner_id=sender.id)
    membership_factory(circle_id=circle.id, user_id=sender.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    db_session.add(models.DeviceToken(
        user_id=recipient.id, token="fcm-token-concurrent", platform="android"
    ))
    db_session.commit()
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post(
        "/sos", headers=auth_headers(sender),
        json={"circle_id": circle.id, "message": "Prueba concurrente"},
    )
    assert created.status_code == 201

    provider_entered = Event()
    release_provider = Event()
    provider_calls = []

    def blocking_provider(*args, **kwargs):
        provider_calls.append(1)
        provider_entered.set()
        assert release_provider.wait(timeout=10), "Timeout esperando liberar proveedor simulado"
        return 1, []

    monkeypatch.setattr("app.main.send_fcm", blocking_provider)
    with ThreadPoolExecutor(max_workers=2) as pool:
        first = pool.submit(main._process_sos_notification_outbox)
        assert provider_entered.wait(timeout=10), "El primer worker no reclamó la entrega"
        second = pool.submit(main._process_sos_notification_outbox)
        second_result = second.result(timeout=10)
        release_provider.set()
        first_result = first.result(timeout=10)

    assert second_result == 0
    assert first_result == 1
    assert len(provider_calls) == 1
    row = db_session.query(models.SosNotificationDelivery).filter_by(
        event_id=created.json()["id"], recipient_user_id=recipient.id
    ).one()
    db_session.refresh(row)
    assert row.status == "sent"
    assert row.claim_token is None

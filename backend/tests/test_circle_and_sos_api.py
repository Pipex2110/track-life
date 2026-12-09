from unittest.mock import AsyncMock

import pytest

from app import models


def _circle_with_members(circle_factory, membership_factory, user_factory):
    owner = user_factory()
    member = user_factory()
    outsider = user_factory()
    circle = circle_factory(owner_id=owner.id)
    circle_id = circle.id
    membership_factory(circle_id=circle_id, user_id=owner.id, role="owner")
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


def test_invite_is_single_use_and_join_defaults_to_private(client, db_session, user_factory,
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
    stored_invite = db_session.query(models.Invite).one()
    assert stored_invite.code != code
    assert stored_invite.code == __import__("hashlib").sha256(code.encode("utf-8")).hexdigest()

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


@pytest.mark.parametrize("lease_timestamp", ["expired", "missing"])
def test_sos_outbox_reclaims_expired_or_legacy_processing_lease(
    lease_timestamp, client, db_session, user_factory, circle_factory,
    membership_factory, auth_headers, monkeypatch,
):
    from datetime import datetime, timedelta, timezone
    from app import models, main

    sender, recipient = user_factory(), user_factory()
    circle = circle_factory(owner_id=sender.id)
    membership_factory(circle_id=circle.id, user_id=sender.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    db_session.add(models.DeviceToken(
        user_id=recipient.id, token=f"fcm-token-lease-{lease_timestamp}", platform="android"
    ))
    db_session.commit()
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post(
        "/sos", headers=auth_headers(sender),
        json={"circle_id": circle.id, "message": "Ayuda"},
    )
    row = db_session.query(models.SosNotificationDelivery).filter_by(
        event_id=created.json()["id"], recipient_user_id=recipient.id
    ).one()
    row.status = "processing"
    row.claimed_at = (
        None if lease_timestamp == "missing"
        else datetime.now(timezone.utc) - timedelta(minutes=3)
    )
    row.claim_token = None
    db_session.commit()

    monkeypatch.setattr("app.main.send_fcm", lambda *args, **kwargs: (1, []))
    assert main._process_sos_notification_outbox() == 1
    db_session.refresh(row)
    assert row.status == "sent"
    assert row.claimed_at is None
    assert row.claim_token is None
    assert row.attempts == 1



def test_sos_outbox_stale_worker_cannot_overwrite_reclaimed_delivery(
    client, db_session, user_factory, circle_factory, membership_factory,
    auth_headers, monkeypatch,
):
    """A real PostgreSQL lease takeover fences the original in-flight worker."""
    from concurrent.futures import ThreadPoolExecutor
    from datetime import datetime, timedelta, timezone
    from threading import Event, Lock
    import pytest
    from app import main, models
    from app.db import engine

    if engine.dialect.name != "postgresql":
        pytest.skip("La recuperación concurrente de leases requiere PostgreSQL real")

    sender, recipient = user_factory(), user_factory()
    circle = circle_factory(owner_id=sender.id)
    membership_factory(circle_id=circle.id, user_id=sender.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    db_session.add_all([
        models.DeviceToken(
            user_id=recipient.id, token="fcm-token-stale-worker", platform="android"
        ),
        models.DeviceToken(
            user_id=recipient.id, token="invalid-token-stale-worker", platform="android"
        ),
    ])
    db_session.commit()
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post(
        "/sos", headers=auth_headers(sender),
        json={"circle_id": circle.id, "message": "Prueba de takeover real"},
    )
    assert created.status_code == 201

    first_provider_started = Event()
    release_first_provider = Event()
    second_provider_started = Event()
    call_lock = Lock()
    provider_calls = []

    def provider_with_slow_first_call(*args, **kwargs):
        with call_lock:
            provider_calls.append(1)
            call_number = len(provider_calls)
        if call_number == 1:
            first_provider_started.set()
            assert release_first_provider.wait(timeout=15), (
                "Timeout esperando liberar la primera llamada FCM"
            )
            # A stale worker must not overwrite state or delete invalid tokens.
            return 0, ["invalid-token-stale-worker"]
        second_provider_started.set()
        return 1, []

    monkeypatch.setattr("app.main.send_fcm", provider_with_slow_first_call)
    with ThreadPoolExecutor(max_workers=2) as pool:
        first_worker = pool.submit(main._process_sos_notification_outbox)
        assert first_provider_started.wait(timeout=10), (
            "El primer worker no llegó al proveedor"
        )

        # Expire the first worker's lease in an independent PostgreSQL session.
        with main.SessionLocal() as lease_db:
            row = lease_db.query(models.SosNotificationDelivery).filter_by(
                event_id=created.json()["id"], recipient_user_id=recipient.id
            ).one()
            row.claimed_at = datetime.now(timezone.utc) - timedelta(minutes=3)
            lease_db.commit()

        second_worker = pool.submit(main._process_sos_notification_outbox)
        assert second_provider_started.wait(timeout=10), (
            "El segundo worker no recuperó la lease vencida"
        )
        second_result = second_worker.result(timeout=10)
        release_first_provider.set()
        first_result = first_worker.result(timeout=10)

    assert second_result == 1
    assert first_result == 0
    assert len(provider_calls) == 2

    row = db_session.query(models.SosNotificationDelivery).filter_by(
        event_id=created.json()["id"], recipient_user_id=recipient.id
    ).one()
    db_session.refresh(row)
    assert row.status == "sent"
    assert row.sent_at is not None
    assert row.attempts == 1
    assert row.claimed_at is None
    assert row.claim_token is None
    assert db_session.query(models.DeviceToken).filter_by(
        token="invalid-token-stale-worker", user_id=recipient.id
    ).one_or_none() is not None


@pytest.mark.parametrize("transition", ["acknowledge", "resolve"])
def test_sos_outbox_inflight_delivery_respects_ack_and_resolution(
    transition, client, db_session, user_factory, circle_factory,
    membership_factory, auth_headers, monkeypatch,
):
    """ACK/resolution committed during FCM I/O fences the in-flight worker."""
    from concurrent.futures import ThreadPoolExecutor
    from threading import Event
    import pytest
    from app import main, models
    from app.db import engine

    if engine.dialect.name != "postgresql":
        pytest.skip("La transición durante envío requiere PostgreSQL real")

    sender, recipient = user_factory(), user_factory()
    circle = circle_factory(owner_id=sender.id)
    membership_factory(circle_id=circle.id, user_id=sender.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=recipient.id, role="member")
    db_session.add_all([
        models.DeviceToken(
            user_id=recipient.id, token=f"fcm-inflight-{transition}", platform="android"
        ),
        models.DeviceToken(
            user_id=recipient.id, token=f"invalid-inflight-{transition}", platform="android"
        ),
    ])
    db_session.commit()
    monkeypatch.setattr("app.main.hub.broadcast", AsyncMock())
    created = client.post(
        "/sos", headers=auth_headers(sender),
        json={"circle_id": circle.id, "message": "Cambio de estado en vuelo"},
    )
    assert created.status_code == 201

    provider_started = Event()
    release_provider = Event()

    def blocked_provider(*args, **kwargs):
        provider_started.set()
        assert release_provider.wait(timeout=15), (
            "Timeout esperando liberar llamada FCM en vuelo"
        )
        return 1, [f"invalid-inflight-{transition}"]

    monkeypatch.setattr("app.main.send_fcm", blocked_provider)
    with ThreadPoolExecutor(max_workers=1) as pool:
        worker = pool.submit(main._process_sos_notification_outbox)
        assert provider_started.wait(timeout=10), "El worker no llegó al proveedor"

        if transition == "acknowledge":
            response = client.post(
                f"/sos/{created.json()['id']}/ack",
                headers=auth_headers(recipient),
            )
            assert response.status_code == 200
        else:
            response = client.patch(
                f"/sos/{created.json()['id']}",
                headers=auth_headers(sender),
                json={"status": "resolved"},
            )
            assert response.status_code == 200
            assert response.json()["status"] == "resolved"

        release_provider.set()
        assert worker.result(timeout=10) == 0

    row = db_session.query(models.SosNotificationDelivery).filter_by(
        event_id=created.json()["id"], recipient_user_id=recipient.id
    ).one()
    db_session.refresh(row)
    if transition == "acknowledge":
        assert row.status == "acknowledged"
        assert row.acknowledged_at is not None
    else:
        assert row.status == "cancelled"
        event = db_session.get(models.SosEvent, created.json()["id"])
        assert event.status == "resolved"
    assert row.attempts == 0
    assert row.claimed_at is None
    assert row.claim_token is None
    assert db_session.query(models.DeviceToken).filter_by(
        token=f"invalid-inflight-{transition}", user_id=recipient.id
    ).one_or_none() is not None


def test_sos_outbox_postgres_workers_do_not_send_same_active_claim(
    client, db_session, user_factory, circle_factory, membership_factory,
    auth_headers, monkeypatch,
):
    """Verify independent workers respect an already-active PostgreSQL lease."""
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


def test_deleting_circle_closes_all_realtime_connections(
    client, user_factory, circle_factory, membership_factory, auth_headers, monkeypatch
):
    owner = user_factory()
    circle = circle_factory(owner_id=owner.id)
    circle_id = circle.id  # Preserve the identifier before the DELETE expires ORM state.
    membership_factory(circle_id=circle_id, user_id=owner.id, role="owner")
    disconnect = AsyncMock()
    broadcast = AsyncMock()
    monkeypatch.setattr("app.main.hub.disconnect_circle", disconnect)
    monkeypatch.setattr("app.main.hub.broadcast", broadcast)

    response = client.delete(f"/circles/{circle_id}", headers=auth_headers(owner))

    assert response.status_code == 204
    disconnect.assert_awaited_once_with(circle_id)
    broadcast.assert_awaited_once_with(
        circle_id, {"type": "circle_deleted", "circle_id": circle_id}
    )


def test_deleting_account_revokes_its_realtime_connections(
    client, db_session, user_factory, circle_factory, membership_factory,
    auth_headers, monkeypatch
):
    from app.models import User
    owner, member = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=member.id, role="member")
    # Seed representative private records and a device token so account deletion
    # proves it removes server-side state, not only the user row and sockets.
    db_session.add_all([
        models.Location(user_id=member.id, latitude=9.9, longitude=-84.1),
        models.SyncOperation(
            user_id=member.id, operation_id="delete-account-sync-op",
            operation_type="location", result_json="{}",
        ),
        models.DeviceToken(
            user_id=member.id, token="delete-account-fcm-token", platform="android",
        ),
    ])
    db_session.commit()
    disconnect = AsyncMock()
    broadcast = AsyncMock()
    monkeypatch.setattr("app.main.hub.disconnect_user", disconnect)
    monkeypatch.setattr("app.main.hub.broadcast", broadcast)

    response = client.post(
        "/users/me/delete",
        headers=auth_headers(member),
        json={"password": "contraseña-segura-123"},
    )

    assert response.status_code == 204
    disconnect.assert_awaited_once_with(circle.id, member.id)
    broadcast.assert_awaited_once_with(
        circle.id, {"type": "member_left", "user_id": member.id, "circle_id": circle.id}
    )
    assert db_session.get(User, member.id) is None
    assert db_session.query(models.Membership).filter_by(user_id=member.id).count() == 0
    assert db_session.query(models.Location).filter_by(user_id=member.id).count() == 0
    assert db_session.query(models.SyncOperation).filter_by(user_id=member.id).count() == 0
    assert db_session.query(models.DeviceToken).filter_by(user_id=member.id).count() == 0
    assert db_session.query(models.RefreshSession).filter_by(user_id=member.id).count() == 0

def test_location_broadcast_finishes_before_sharing_revocation(
    db_session, user_factory, circle_factory, membership_factory, monkeypatch,
):
    """A location already being sent must precede the revocation event."""
    import asyncio
    from app import main, schemas

    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership_factory(
        circle_id=circle.id, user_id=user.id, role="owner", sharing_enabled=True
    )

    async def scenario():
        events = []
        location_started = asyncio.Event()
        release_location = asyncio.Event()

        async def controlled_broadcast(circle_id, payload):
            events.append(payload["type"])
            if payload["type"] == "location":
                location_started.set()
                await release_location.wait()

        monkeypatch.setattr(main.hub, "broadcast", controlled_broadcast)
        publish = asyncio.create_task(main.publish_location(
            schemas.LocationIn(latitude=9.9, longitude=-84.1),
            db_session, user,
        ))
        await asyncio.wait_for(location_started.wait(), timeout=2)

        revoke = asyncio.create_task(main.set_sharing(
            circle.id, False, db_session, user,
        ))
        await asyncio.sleep(0)
        assert not revoke.done(), "La revocación adelantó al broadcast en curso"

        release_location.set()
        await asyncio.wait_for(asyncio.gather(publish, revoke), timeout=2)
        assert events == ["location", "sharing_revoked"]

    asyncio.run(scenario())


def test_location_started_after_sharing_revocation_is_not_broadcast(
    db_session, user_factory, circle_factory, membership_factory, monkeypatch,
):
    """A location waiting behind a committed revocation must be rejected."""
    import asyncio
    from fastapi import HTTPException
    from app import main, schemas

    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership_factory(
        circle_id=circle.id, user_id=user.id, role="owner", sharing_enabled=True
    )

    async def scenario():
        events = []
        revoke_started = asyncio.Event()
        release_revoke = asyncio.Event()

        async def controlled_broadcast(circle_id, payload):
            events.append(payload["type"])
            if payload["type"] == "sharing_revoked":
                revoke_started.set()
                await release_revoke.wait()

        monkeypatch.setattr(main.hub, "broadcast", controlled_broadcast)
        revoke = asyncio.create_task(main.set_sharing(
            circle.id, False, db_session, user,
        ))
        await asyncio.wait_for(revoke_started.wait(), timeout=2)

        publish = asyncio.create_task(main.publish_location(
            schemas.LocationIn(latitude=9.9, longitude=-84.1),
            db_session, user,
        ))
        await asyncio.sleep(0)
        assert not publish.done(), "La publicación ignoró la revocación en curso"

        release_revoke.set()
        await asyncio.wait_for(revoke, timeout=2)
        with pytest.raises(HTTPException) as error:
            await asyncio.wait_for(publish, timeout=2)
        assert error.value.status_code == 403
        assert events == ["sharing_revoked"]

    asyncio.run(scenario())




def test_offline_location_sync_waits_for_sharing_revocation(
    db_session, user_factory, circle_factory, membership_factory, monkeypatch,
):
    """Offline GPS cannot be committed using consent read before revocation."""
    import asyncio
    from app import main, schemas

    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership_factory(
        circle_id=circle.id, user_id=user.id, role="owner", sharing_enabled=True
    )

    async def scenario():
        revoke_started = asyncio.Event()
        release_revoke = asyncio.Event()

        async def controlled_broadcast(circle_id, payload):
            if payload["type"] == "sharing_revoked":
                revoke_started.set()
                await release_revoke.wait()

        monkeypatch.setattr(main.hub, "broadcast", controlled_broadcast)
        revoke = asyncio.create_task(main.set_sharing(
            circle.id, False, db_session, user,
        ))
        await asyncio.wait_for(revoke_started.wait(), timeout=2)

        sync_task = asyncio.create_task(main.sync(
            schemas.SyncIn(operations=[{
                "operation_id": "offline-location-after-revoke",
                "type": "location",
                "payload": {"latitude": 9.9, "longitude": -84.1},
            }]),
            db_session, user,
        ))
        await asyncio.sleep(0)
        assert not sync_task.done(), "La sincronización ignoró la revocación en curso"

        release_revoke.set()
        await asyncio.wait_for(revoke, timeout=2)
        result = await asyncio.wait_for(sync_task, timeout=2)

        assert result["accepted"] == []
        assert result["rejected"][0]["operation_id"] == "offline-location-after-revoke"
        assert db_session.query(models.Location).filter_by(user_id=user.id).count() == 0
        assert db_session.query(models.SyncOperation).filter_by(
            user_id=user.id, operation_id="offline-location-after-revoke"
        ).count() == 0

    asyncio.run(scenario())


def test_concurrent_invite_consumption_is_single_use_postgresql(
    db_session, user_factory, circle_factory, membership_factory,
):
    """Two concurrent join attempts cannot consume one invite twice on PostgreSQL."""
    import threading
    from datetime import datetime, timedelta, timezone

    import pytest
    from fastapi import HTTPException

    from app import main
    from app.db import SessionLocal, engine

    if engine.dialect.name != "postgresql":
        pytest.skip("La prueba de bloqueo FOR UPDATE requiere PostgreSQL real")

    owner = user_factory()
    first_user, second_user = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")

    raw_code = "concurrent-single-use-invite-code"
    invite = models.Invite(
        circle_id=circle.id,
        code=__import__("hashlib").sha256(raw_code.encode("utf-8")).hexdigest(),
        expires_at=datetime.now(timezone.utc) + timedelta(days=1),
        used=False,
    )
    db_session.add(invite)
    db_session.commit()

    start = threading.Barrier(2)

    def attempt_join(user_id):
        session = SessionLocal()
        try:
            joining_user = session.get(models.User, user_id)
            start.wait(timeout=5)
            try:
                result = main.join_circle(raw_code, session, joining_user)
                return ("joined", result["circle_id"])
            except HTTPException as exc:
                return ("rejected", exc.status_code)
        finally:
            session.close()

    from concurrent.futures import ThreadPoolExecutor

    with ThreadPoolExecutor(max_workers=2) as pool:
        results = list(pool.map(attempt_join, (first_user.id, second_user.id)))

    assert sorted(result[0] for result in results) == ["joined", "rejected"]
    assert next(result[1] for result in results if result[0] == "rejected") == 404

    db_session.expire_all()
    stored_invite = db_session.query(models.Invite).filter_by(code=invite.code).one()
    assert stored_invite.used is True
    joined_members = db_session.query(models.Membership).filter(
        models.Membership.circle_id == circle.id,
        models.Membership.role == "member",
    ).all()
    assert len(joined_members) == 1


def test_circle_owner_must_transfer_or_delete_circle_before_account_deletion(
    client, user_factory, circle_factory, membership_factory, auth_headers,
):
    owner = user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")

    response = client.post(
        "/users/me/delete",
        headers=auth_headers(owner),
        json={"password": "contraseña-segura-123"},
    )

    assert response.status_code == 409


def test_sos_creation_is_rate_limited_per_account(client, user_factory, circle_factory,
                                                  membership_factory, auth_headers, monkeypatch):
    from app.config import settings
    from app.ratelimit import limiter

    owner, member = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=member.id, role="member")
    monkeypatch.setattr(settings, "rate_limit_enabled", True)
    monkeypatch.setattr(settings, "sos_rate_limit_per_minute", 1)
    limiter.reset()

    first = client.post("/sos", headers=auth_headers(member),
                        json={"circle_id": circle.id, "message": "Ayuda"})
    second = client.post("/sos", headers=auth_headers(member),
                         json={"circle_id": circle.id, "message": "Otra alerta"})
    other_user = client.post("/sos", headers=auth_headers(owner),
                             json={"circle_id": circle.id, "message": "Ayuda independiente"})
    assert first.status_code == 201
    assert second.status_code == 429
    assert other_user.status_code == 201


def test_sync_sos_creation_uses_same_per_account_limit(client, user_factory, circle_factory,
                                                       membership_factory, auth_headers, monkeypatch):
    from app.config import settings
    from app.ratelimit import limiter

    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership_factory(circle_id=circle.id, user_id=user.id, role="owner")
    monkeypatch.setattr(settings, "rate_limit_enabled", True)
    monkeypatch.setattr(settings, "sos_rate_limit_per_minute", 1)
    limiter.reset()

    response = client.post("/sync", headers=auth_headers(user), json={"operations": [
        {"operation_id": "sos-operation-0001", "type": "sos",
         "payload": {"circle_id": circle.id, "message": "SOS uno"}},
        {"operation_id": "sos-operation-0002", "type": "sos",
         "payload": {"circle_id": circle.id, "message": "SOS dos"}},
    ]})
    assert response.status_code == 200
    assert len(response.json()["accepted"]) == 1
    assert len(response.json()["rejected"]) == 1
    assert response.json()["rejected"][0]["retryable"] is True


def test_admin_cannot_remove_another_admin_but_owner_can(
    client, user_factory, circle_factory, membership_factory, auth_headers
):
    owner, admin, another_admin = user_factory(), user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=admin.id, role="admin")
    membership_factory(circle_id=circle.id, user_id=another_admin.id, role="admin")

    denied = client.delete(
        f"/circles/{circle.id}/members/{another_admin.id}",
        headers=auth_headers(admin),
    )
    assert denied.status_code == 403

    allowed = client.delete(
        f"/circles/{circle.id}/members/{another_admin.id}",
        headers=auth_headers(owner),
    )
    assert allowed.status_code == 204


def test_member_removal_holds_session_lock_until_websocket_revocation(
    client, user_factory, circle_factory, membership_factory, auth_headers, monkeypatch
):
    from app import main

    owner, member = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=member.id, role="member")
    lock_states = []

    async def observe_disconnect(circle_id, user_id):
        lock_states.append(main._user_session_lock(user_id).locked())

    monkeypatch.setattr(main.hub, "disconnect_user", observe_disconnect)
    response = client.delete(
        f"/circles/{circle.id}/members/{member.id}", headers=auth_headers(owner)
    )
    assert response.status_code == 204
    assert lock_states == [True]


def test_leaving_circle_holds_session_lock_until_websocket_revocation(
    client, user_factory, circle_factory, membership_factory, auth_headers, monkeypatch
):
    from app import main

    owner, member = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=member.id, role="member")
    lock_states = []

    async def observe_disconnect(circle_id, user_id):
        lock_states.append(main._user_session_lock(user_id).locked())

    monkeypatch.setattr(main.hub, "disconnect_user", observe_disconnect)
    response = client.delete(f"/circles/{circle.id}/leave", headers=auth_headers(member))
    assert response.status_code == 204
    assert lock_states == [True]


def test_circle_deletion_serializes_with_inflight_invitation_join_postgresql(
    db_session, user_factory, circle_factory, membership_factory, monkeypatch,
):
    """A join waiting on the circle row lock must not recreate membership after deletion."""
    import asyncio
    import threading
    from concurrent.futures import ThreadPoolExecutor
    from datetime import datetime, timedelta, timezone

    import pytest
    from fastapi import HTTPException
    from sqlalchemy import event, select

    from app import main
    from app.db import SessionLocal, engine

    if engine.dialect.name != "postgresql":
        pytest.skip("La carrera join/delete requiere bloqueo de filas PostgreSQL")

    owner, joining_user = user_factory(), user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    raw_code = "join-racing-with-circle-deletion"
    invite = models.Invite(
        circle_id=circle.id,
        code=__import__("hashlib").sha256(raw_code.encode("utf-8")).hexdigest(),
        expires_at=datetime.now(timezone.utc) + timedelta(days=1),
        used=False,
    )
    db_session.add(invite)
    db_session.commit()

    # Hold the exact row lock that delete_circle owns while it removes the circle.
    locked_circle = db_session.scalar(
        select(models.Circle).where(models.Circle.id == circle.id).with_for_update()
    )
    assert locked_circle is not None

    join_reached_circle_lock = threading.Event()
    worker_thread_id = {"value": None}

    def observe_join_lock(connection, cursor, statement, parameters, context, executemany):
        if (
            threading.get_ident() == worker_thread_id["value"]
            and "FROM circles" in statement.lower()
            and "FOR UPDATE" in statement.upper()
        ):
            join_reached_circle_lock.set()

    event.listen(engine, "before_cursor_execute", observe_join_lock)
    monkeypatch.setattr(main.hub, "broadcast", AsyncMock())
    monkeypatch.setattr(main.hub, "disconnect_circle", AsyncMock())

    def attempt_join():
        worker_thread_id["value"] = threading.get_ident()
        with SessionLocal() as session:
            joining = session.get(models.User, joining_user.id)
            try:
                return ("joined", main.join_circle(raw_code, session, joining))
            except HTTPException as error:
                return ("rejected", error.status_code)

    pool = ThreadPoolExecutor(max_workers=1)
    future = pool.submit(attempt_join)
    try:
        assert join_reached_circle_lock.wait(timeout=10), (
            "El intento de unión no llegó al bloqueo de la fila del círculo"
        )
        asyncio.run(main.delete_circle(circle.id, db_session, owner))
        outcome = future.result(timeout=10)
    finally:
        if db_session.in_transaction():
            db_session.rollback()
        pool.shutdown(wait=True)
        event.remove(engine, "before_cursor_execute", observe_join_lock)

    assert outcome == ("rejected", 404)
    db_session.expire_all()
    assert db_session.get(models.Circle, circle.id) is None
    assert db_session.query(models.Membership).filter_by(circle_id=circle.id).count() == 0
    assert db_session.query(models.Invite).filter_by(circle_id=circle.id).count() == 0

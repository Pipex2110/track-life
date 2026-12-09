from datetime import datetime, timedelta, timezone
from unittest.mock import AsyncMock

import pytest

from app import main, models


def test_email_verification_code_is_single_use(client, db_session, user_factory, monkeypatch):
    user = user_factory()
    sent = {}
    def capture(email, code, purpose):
        sent.update(email=email, code=code, purpose=purpose)
        return True
    monkeypatch.setattr(main, "send_auth_code_email", capture)

    response = client.post("/auth/email/verification/request", json={"email": user.email})
    assert response.status_code == 202
    assert sent["purpose"] == "verify_email"
    confirm = client.post("/auth/email/verification/confirm", json={"email": user.email, "code": sent["code"]})
    assert confirm.status_code == 200
    assert confirm.json()["verified"] is True
    again = client.post("/auth/email/verification/confirm", json={"email": user.email, "code": sent["code"]})
    assert again.status_code == 400


def test_password_reset_revokes_refresh_sessions(client, db_session, user_factory, circle_factory, monkeypatch):
    user = user_factory()
    session = main.token_pair(user.id, db_session)
    circle = circle_factory(owner_id=user.id)
    db_session.add(models.SocketTicket(
        user_id=user.id, session_id=db_session.query(models.RefreshSession).filter_by(user_id=user.id).order_by(models.RefreshSession.id.desc()).first().id, circle_id=circle.id,
        ticket_hash=main.refresh_hash("pending-reset-ticket"),
        expires_at=datetime.now(timezone.utc) + timedelta(seconds=60),
    ))
    db_session.commit()
    disconnect = AsyncMock()
    monkeypatch.setattr(main.hub, "disconnect_all_user", disconnect)
    sent = {}
    def capture(email, code, purpose):
        sent.update(code=code, purpose=purpose)
        return True
    monkeypatch.setattr(main, "send_auth_code_email", capture)
    request = client.post("/auth/password/reset/request", json={"email": user.email})
    assert request.status_code == 202
    reset = client.post("/auth/password/reset/confirm", json={
        "email": user.email, "code": sent["code"], "new_password": "Nueva-clave-segura-123"
    })
    assert reset.status_code == 204
    refresh = client.post("/auth/refresh", json={"refresh_token": session["refresh_token"]})
    assert refresh.status_code == 401
    # Password reset must invalidate both refresh credentials and issued access JWTs.
    access = client.get("/users/me", headers={"Authorization": f"Bearer {session['access_token']}"})
    assert access.status_code == 401
    assert db_session.query(models.SocketTicket).filter_by(user_id=user.id).count() == 0
    disconnect.assert_awaited_once_with(user.id)
    login = client.post("/auth/login", json={"email": user.email, "password": "Nueva-clave-segura-123"})
    assert login.status_code == 200


def test_device_token_is_owned_by_authenticated_user(client, db_session, user_factory, auth_headers):
    user = user_factory()
    headers = auth_headers(user)
    token = "fcm-token-for-test-device-" + "x" * 40
    registered = client.post("/devices/fcm-token", headers=headers, json={"token": token})
    assert registered.status_code == 204
    row = db_session.query(models.DeviceToken).filter_by(token=token).one()
    assert row.user_id == user.id
    removed = client.request("DELETE", "/devices/fcm-token", headers=headers, json={"token": token})
    assert removed.status_code == 204
    assert db_session.query(models.DeviceToken).filter_by(token=token).count() == 0


def test_password_change_revokes_device_tokens(client, db_session, user_factory, circle_factory, auth_headers, monkeypatch):
    user = user_factory()
    headers = auth_headers(user)
    circle = circle_factory(owner_id=user.id)
    db_session.add(models.SocketTicket(
        user_id=user.id, session_id=db_session.query(models.RefreshSession).filter_by(user_id=user.id).order_by(models.RefreshSession.id.desc()).first().id, circle_id=circle.id,
        ticket_hash=main.refresh_hash("pending-password-change-ticket"),
        expires_at=datetime.now(timezone.utc) + timedelta(seconds=60),
    ))
    db_session.commit()
    disconnect = AsyncMock()
    monkeypatch.setattr(main.hub, "disconnect_all_user", disconnect)
    token = "fcm-token-password-change-" + "x" * 40
    assert client.post("/devices/fcm-token", headers=headers, json={"token": token}).status_code == 204
    response = client.post("/users/me/password", headers=headers, json={
        "current_password": "contraseña-segura-123",
        "new_password": "Nueva-clave-segura-456",
    })
    assert response.status_code == 204
    assert db_session.query(models.DeviceToken).filter_by(user_id=user.id).count() == 0
    assert db_session.query(models.SocketTicket).filter_by(user_id=user.id).count() == 0
    disconnect.assert_awaited_once_with(user.id)


def test_me_reports_email_verification_state(client, user_factory, auth_headers):
    user = user_factory(email_verified=False)
    response = client.get("/users/me", headers=auth_headers(user))
    assert response.status_code == 200
    assert response.json()["email_verified"] is False


def test_auth_code_invalid_attempts_are_limited(client, db_session, user_factory, monkeypatch):
    user = user_factory()
    sent = {}
    def capture(email, code, purpose):
        sent.update(code=code, purpose=purpose)
        return True
    monkeypatch.setattr(main, "send_auth_code_email", capture)
    assert client.post("/auth/password/reset/request", json={"email": user.email}).status_code == 202
    for _ in range(5):
        response = client.post("/auth/password/reset/confirm", json={
            "email": user.email, "code": "000000", "new_password": "Nueva-clave-segura-123"
        })
        assert response.status_code == 400
    row = db_session.query(models.AuthCode).filter_by(user_id=user.id, purpose="reset_password").one()
    assert row.attempts == 5
    assert row.consumed_at is not None
    # The real code is now unusable after the fifth failed guess.
    response = client.post("/auth/password/reset/confirm", json={
        "email": user.email, "code": sent["code"], "new_password": "Nueva-clave-segura-456"
    })
    assert response.status_code == 400


def test_refresh_token_rotates_and_cannot_be_reused(client, db_session, user_factory):
    user = user_factory()
    initial = main.token_pair(user.id, db_session)

    # The access JWT belongs to the old refresh-session row and must stop working
    # as soon as rotation revokes that row.
    old_access = {"Authorization": f"Bearer {initial['access_token']}"}
    assert client.get("/users/me", headers=old_access).status_code == 200

    rotated = client.post("/auth/refresh", json={"refresh_token": initial["refresh_token"]})
    assert rotated.status_code == 200
    assert rotated.json()["refresh_token"] != initial["refresh_token"]
    assert client.get("/users/me", headers=old_access).status_code == 401

    replay = client.post("/auth/refresh", json={"refresh_token": initial["refresh_token"]})
    assert replay.status_code == 401


def test_logout_revokes_the_access_token_bound_to_its_refresh_session(
    client, db_session, user_factory, circle_factory, monkeypatch
):
    user = user_factory()
    tokens = main.token_pair(user.id, db_session)
    circle = circle_factory(owner_id=user.id)
    db_session.add(models.SocketTicket(
        user_id=user.id, session_id=db_session.query(models.RefreshSession).filter_by(user_id=user.id).order_by(models.RefreshSession.id.desc()).first().id, circle_id=circle.id,
        ticket_hash=main.refresh_hash("pending-logout-ticket"),
        expires_at=datetime.now(timezone.utc) + timedelta(seconds=60),
    ))
    db_session.commit()
    disconnect = AsyncMock()
    monkeypatch.setattr(main.hub, "disconnect_session", disconnect)
    headers = {"Authorization": f"Bearer {tokens['access_token']}"}

    assert client.get("/users/me", headers=headers).status_code == 200
    logout = client.post("/auth/logout", json={"refresh_token": tokens["refresh_token"]})
    assert logout.status_code == 204
    assert client.get("/users/me", headers=headers).status_code == 401
    assert db_session.query(models.SocketTicket).filter_by(user_id=user.id).count() == 0
    disconnect.assert_awaited_once_with(user.id, db_session.query(models.RefreshSession).filter_by(user_id=user.id).order_by(models.RefreshSession.id.desc()).first().id)


def test_live_hub_disconnect_session_preserves_other_device_connections():
    import asyncio
    from unittest.mock import AsyncMock

    async def scenario():
        hub = main.LiveHub()
        first = AsyncMock()
        second = AsyncMock()
        first.close = AsyncMock()
        second.close = AsyncMock()
        assert await hub.join(7, first, 42, 1001)
        assert await hub.join(7, second, 42, 1002)
        await hub.disconnect_session(42, 1001)
        first.close.assert_awaited_once()
        second.close.assert_not_awaited()
        assert hub.connections[7][second] == (42, 1002)

    asyncio.run(scenario())


@pytest.mark.parametrize(
    ("path", "purpose"),
    [
        ("/auth/email/verification/request", "verify_email"),
        ("/auth/password/reset/request", "reset_password"),
    ],
)
def test_auth_code_request_invalidates_code_when_email_delivery_fails(
    client, db_session, user_factory, monkeypatch, path, purpose
):
    user = user_factory()
    monkeypatch.setattr(main, "send_auth_code_email", lambda *args: False)

    response = client.post(path, json={"email": user.email})
    unknown_account = client.post(path, json={"email": "missing-account@example.com"})

    # Keep the response indistinguishable so the endpoint does not enumerate accounts.
    assert response.status_code == unknown_account.status_code == 202
    assert response.json() == unknown_account.json()

    row = db_session.query(models.AuthCode).filter_by(
        user_id=user.id, purpose=purpose
    ).one()
    assert row.consumed_at is not None


def test_password_change_is_rate_limited_after_failed_current_password(
    client, user_factory, auth_headers, monkeypatch
):
    from app.config import settings
    from app.ratelimit import limiter

    user = user_factory()
    headers = auth_headers(user)
    monkeypatch.setattr(settings, "rate_limit_enabled", True)
    monkeypatch.setattr(settings, "auth_rate_limit_per_minute", 1)
    limiter.reset()

    payload = {"current_password": "incorrecta", "new_password": "nueva-contrasena-segura"}
    first = client.post("/users/me/password", headers=headers, json=payload)
    second = client.post("/users/me/password", headers=headers, json=payload)
    assert first.status_code == 400
    assert second.status_code == 429

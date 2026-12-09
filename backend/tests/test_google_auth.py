from app import main, models


def _google_claims(monkeypatch, *, subject="google-subject-1", email="google@example.com"):
    monkeypatch.setattr(main.settings, "google_web_client_id", "test-web-client.apps.googleusercontent.com")
    monkeypatch.setattr(
        main.google_id_token,
        "verify_oauth2_token",
        lambda token, request, audience: {
            "sub": subject,
            "email": email,
            "email_verified": True,
            "name": "Google User",
            "aud": audience,
        },
    )


def test_google_sign_in_creates_verified_account_and_session(client, db_session, monkeypatch):
    _google_claims(monkeypatch)
    response = client.post("/auth/google", json={"id_token": "x" * 120})
    assert response.status_code == 200
    assert response.json()["access_token"]
    user = db_session.query(models.User).filter_by(email="google@example.com").one()
    identity = db_session.query(models.GoogleIdentity).filter_by(user_id=user.id).one()
    assert user.email_verified is True
    assert identity.subject == "google-subject-1"


def test_google_sign_in_reuses_existing_identity(client, db_session, user_factory, monkeypatch):
    user = user_factory(email="google@example.com", email_verified=True)
    db_session.add(models.GoogleIdentity(user_id=user.id, subject="google-subject-1", email=user.email))
    db_session.commit()
    _google_claims(monkeypatch)
    response = client.post("/auth/google", json={"id_token": "x" * 120})
    assert response.status_code == 200
    assert response.json()["refresh_token"]


def test_google_sign_in_does_not_implicitly_merge_password_account(client, user_factory, monkeypatch):
    user_factory(email="google@example.com")
    _google_claims(monkeypatch)
    response = client.post("/auth/google", json={"id_token": "x" * 120})
    assert response.status_code == 409


def test_google_sign_in_rejects_unverified_email(client, monkeypatch):
    _google_claims(monkeypatch)
    monkeypatch.setattr(
        main.google_id_token, "verify_oauth2_token",
        lambda token, request, audience: {
            "sub": "google-subject-1", "email": "google@example.com",
            "email_verified": False, "aud": audience,
        },
    )
    response = client.post("/auth/google", json={"id_token": "x" * 120})
    assert response.status_code == 401


def test_google_sign_in_requires_server_client_configuration(client, monkeypatch):
    monkeypatch.setattr(main.settings, "google_web_client_id", None)
    response = client.post("/auth/google", json={"id_token": "x" * 120})
    assert response.status_code == 503

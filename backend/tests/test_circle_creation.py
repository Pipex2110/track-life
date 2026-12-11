from app.config import settings
from app.ratelimit import limiter

def test_create_circle_persists_owner_membership_and_is_listed(client, db_session, user_factory, auth_headers):
    owner = user_factory()
    response = client.post(
        "/circles",
        headers=auth_headers(owner),
        json={"name": "Familia"},
    )
    assert response.status_code == 201
    created = response.json()
    assert created["name"] == "Familia"
    assert created["role"] == "owner"

    listed = client.get("/circles", headers=auth_headers(owner))
    assert listed.status_code == 200
    assert [circle["id"] for circle in listed.json()] == [created["id"]]

    members = client.get(f"/circles/{created['id']}/members", headers=auth_headers(owner))
    assert members.status_code == 200
    assert len(members.json()) == 1
    assert members.json()[0]["user_id"] == owner.id
    assert members.json()[0]["role"] == "owner"



def test_invite_creation_and_join_attempts_are_rate_limited(
    client, user_factory, auth_headers, monkeypatch
):
    owner = user_factory()
    headers = auth_headers(owner)
    circle = client.post("/circles", headers=headers, json={"name": "Familia"})
    assert circle.status_code == 201
    circle_id = circle.json()["id"]

    monkeypatch.setattr(settings, "rate_limit_enabled", True)
    monkeypatch.setattr(settings, "auth_rate_limit_per_minute", 1)
    limiter.reset()

    first_invite = client.post(f"/circles/{circle_id}/invites", headers=headers)
    second_invite = client.post(f"/circles/{circle_id}/invites", headers=headers)
    assert first_invite.status_code == 200
    assert second_invite.status_code == 429

    # Invalid codes are still rate-limited, preventing cheap invitation guessing.
    limiter.reset()
    first_join = client.post("/circles/join/invalid-invitation-code", headers=headers)
    second_join = client.post("/circles/join/invalid-invitation-code", headers=headers)
    assert first_join.status_code == 404
    assert second_join.status_code == 429


def test_circle_creation_is_rate_limited(client, user_factory, auth_headers, monkeypatch):
    owner = user_factory()
    headers = auth_headers(owner)
    monkeypatch.setattr(settings, "rate_limit_enabled", True)
    monkeypatch.setattr(settings, "auth_rate_limit_per_minute", 1)
    limiter.reset()

    first = client.post("/circles", headers=headers, json={"name": "Familia"})
    second = client.post("/circles", headers=headers, json={"name": "Otro círculo"})
    assert first.status_code == 201
    assert second.status_code == 429

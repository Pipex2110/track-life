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


import asyncio
from unittest.mock import AsyncMock

from app import main, models


def test_sharing_endpoint_broadcasts_revocation(db_session, user_factory, circle_factory, membership_factory, monkeypatch):
    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership = membership_factory(circle_id=circle.id, user_id=user.id, sharing_enabled=True)
    broadcast = AsyncMock()
    monkeypatch.setattr(main.hub, "broadcast", broadcast)

    result = asyncio.run(main.set_sharing(circle.id, False, db_session, user))

    assert result["sharing_enabled"] is False
    broadcast.assert_awaited_once()
    args = broadcast.await_args.args
    assert args[0] == circle.id
    assert args[1]["type"] == "sharing_revoked"
    assert args[1]["user_id"] == user.id


def test_sharing_endpoint_broadcasts_enable(db_session, user_factory, circle_factory, membership_factory, monkeypatch):
    user = user_factory()
    circle = circle_factory(owner_id=user.id)
    membership = membership_factory(circle_id=circle.id, user_id=user.id, sharing_enabled=False)
    broadcast = AsyncMock()
    monkeypatch.setattr(main.hub, "broadcast", broadcast)

    result = asyncio.run(main.set_sharing(circle.id, True, db_session, user))

    assert result["sharing_enabled"] is True
    broadcast.assert_awaited_once()
    assert broadcast.await_args.args[1]["type"] == "sharing_enabled"


def test_remove_member_broadcasts_and_deletes_membership(db_session, user_factory, circle_factory, membership_factory, monkeypatch):
    owner = user_factory()
    target = user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=target.id, role="member", sharing_enabled=True)
    broadcast = AsyncMock()
    monkeypatch.setattr(main.hub, "broadcast", broadcast)

    result = asyncio.run(main.remove_circle_member(circle.id, target.id, db_session, owner))

    assert result is None
    assert db_session.query(models.Membership).filter_by(circle_id=circle.id, user_id=target.id).first() is None
    broadcast.assert_awaited_once()
    payload = broadcast.await_args.args[1]
    assert payload["type"] == "member_removed"
    assert payload["user_id"] == target.id


def test_member_can_leave_and_broadcasts(db_session, user_factory, circle_factory, membership_factory, monkeypatch):
    owner = user_factory()
    member = user_factory()
    circle = circle_factory(owner_id=owner.id)
    membership_factory(circle_id=circle.id, user_id=owner.id, role="owner")
    membership_factory(circle_id=circle.id, user_id=member.id, role="member")
    broadcast = AsyncMock()
    monkeypatch.setattr(main.hub, "broadcast", broadcast)

    result = asyncio.run(main.leave_circle(circle.id, db_session, member))

    assert result is None
    assert db_session.query(models.Membership).filter_by(circle_id=circle.id, user_id=member.id).first() is None
    broadcast.assert_awaited_once()
    payload = broadcast.await_args.args[1]
    assert payload["type"] == "member_left"
    assert payload["user_id"] == member.id

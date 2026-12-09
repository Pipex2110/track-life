import asyncio

import pytest

from app.main import LiveHub


class BlockingWebSocket:
    def __init__(self):
        self.accept_started = asyncio.Event()
        self.allow_accept = asyncio.Event()
        self.accepted = False
        self.closed = []

    async def accept(self):
        self.accept_started.set()
        await self.allow_accept.wait()
        self.accepted = True

    async def close(self, code, reason):
        self.closed.append((code, reason))


class FailingWebSocket:
    async def accept(self):
        raise RuntimeError("handshake failed")

    async def close(self, code, reason):
        raise AssertionError("No se esperaba cerrar este socket")


def test_live_hub_reserves_per_circle_capacity_during_concurrent_handshakes():
    async def scenario():
        hub = LiveHub()
        hub.MAX_CONNECTIONS_PER_CIRCLE = 1
        hub.MAX_CONNECTIONS_TOTAL = 5
        first, second = BlockingWebSocket(), BlockingWebSocket()

        first_join = asyncio.create_task(hub.join(10, first, 1, 101))
        await asyncio.wait_for(first.accept_started.wait(), timeout=1)

        # The first handshake has not completed, but its reservation must
        # prevent another socket from passing the same per-circle limit.
        assert await hub.join(10, second, 2, 202) is False
        assert second.closed and second.closed[0][0] == 1013

        first.allow_accept.set()
        assert await asyncio.wait_for(first_join, timeout=1) is True
        assert hub.connection_count == 1
        assert hub.connections[10][first] == (1, 101)
        assert hub._pending_total == 0
        assert hub._pending_by_circle == {}

    asyncio.run(scenario())


def test_live_hub_reserves_global_capacity_across_circles():
    async def scenario():
        hub = LiveHub()
        hub.MAX_CONNECTIONS_PER_CIRCLE = 5
        hub.MAX_CONNECTIONS_TOTAL = 1
        first, second = BlockingWebSocket(), BlockingWebSocket()

        first_join = asyncio.create_task(hub.join(10, first, 1, 101))
        await asyncio.wait_for(first.accept_started.wait(), timeout=1)

        assert await hub.join(20, second, 2, 202) is False
        assert second.closed and second.closed[0][0] == 1013

        first.allow_accept.set()
        assert await asyncio.wait_for(first_join, timeout=1) is True
        assert hub.connection_count == 1
        assert hub._pending_total == 0

    asyncio.run(scenario())


def test_live_hub_releases_capacity_reservation_when_accept_fails():
    async def scenario():
        hub = LiveHub()
        hub.MAX_CONNECTIONS_PER_CIRCLE = 1
        hub.MAX_CONNECTIONS_TOTAL = 1

        try:
            await hub.join(10, FailingWebSocket(), 1, 101)
        except RuntimeError as exc:
            assert str(exc) == "handshake failed"
        else:
            raise AssertionError("Se esperaba propagar el fallo del handshake")

        assert hub.connection_count == 0
        assert hub._pending_total == 0
        assert hub._pending_by_circle == {}

        succeeding = BlockingWebSocket()
        join_task = asyncio.create_task(hub.join(10, succeeding, 2, 202))
        await asyncio.wait_for(succeeding.accept_started.wait(), timeout=1)
        succeeding.allow_accept.set()
        assert await asyncio.wait_for(join_task, timeout=1) is True
        assert hub.connection_count == 1

    asyncio.run(scenario())


class BlockingSendWebSocket:
    def __init__(self):
        self.send_started = asyncio.Event()
        self.allow_send = asyncio.Event()
        self.sent = []
        self.closed = []

    async def accept(self):
        pass

    async def send_json(self, payload):
        self.send_started.set()
        await self.allow_send.wait()
        self.sent.append(payload)

    async def close(self, code, reason):
        self.closed.append((code, reason))


@pytest.mark.parametrize(
    "revoke",
    [
        lambda hub: hub.disconnect_user(10, 7),
        lambda hub: hub.disconnect_all_user(7),
        lambda hub: hub.disconnect_session(7, 11),
        lambda hub: hub.disconnect_circle(10),
    ],
    ids=["membership", "all-sessions", "session", "circle"],
)
def test_live_hub_revocation_waits_for_inflight_broadcast_and_blocks_later_sends(revoke):
    async def scenario():
        hub = LiveHub()
        ws = BlockingSendWebSocket()
        assert await hub.join(10, ws, 7, 11) is True

        broadcast = asyncio.create_task(hub.broadcast(10, {"type": "private_update"}))
        await asyncio.wait_for(ws.send_started.wait(), timeout=1)

        revocation = asyncio.create_task(revoke(hub))
        # Revocation removes the socket immediately but must wait for the
        # already-started send to finish before reporting completion.
        await asyncio.sleep(0)
        assert not revocation.done()
        assert ws.closed == []

        ws.allow_send.set()
        await asyncio.wait_for(broadcast, timeout=1)
        await asyncio.wait_for(revocation, timeout=1)

        assert ws.sent == [{"type": "private_update"}]
        assert len(ws.closed) == 1
        assert ws.closed[0][0] == 1008

        # A broadcast started after revocation must not reach the removed socket.
        await hub.broadcast(10, {"type": "must_not_be_delivered"})
        assert ws.sent == [{"type": "private_update"}]
        assert hub.connection_count == 0

    asyncio.run(scenario())



def test_live_hub_times_out_stalled_broadcast_and_removes_socket():
    async def scenario():
        hub = LiveHub()
        hub.SOCKET_IO_TIMEOUT_SECONDS = 0.01
        ws = BlockingSendWebSocket()
        assert await hub.join(10, ws, 7, 11) is True

        await asyncio.wait_for(
            hub.broadcast(10, {"type": "private_update"}),
            timeout=0.5,
        )

        assert ws.send_started.is_set()
        assert hub.connection_count == 0
        assert ws.closed == [(1011, "Conexión inestable")]
        assert ws not in hub._send_locks

    asyncio.run(scenario())


class BlockingCloseWebSocket(BlockingSendWebSocket):
    def __init__(self):
        super().__init__()
        self.close_started = asyncio.Event()
        self.allow_close = asyncio.Event()

    async def close(self, code, reason):
        self.close_started.set()
        await self.allow_close.wait()
        self.closed.append((code, reason))


def test_live_hub_bounds_stalled_close_during_revocation():
    async def scenario():
        hub = LiveHub()
        hub.SOCKET_IO_TIMEOUT_SECONDS = 0.01
        ws = BlockingCloseWebSocket()
        assert await hub.join(10, ws, 7, 11) is True

        await asyncio.wait_for(hub.disconnect_circle(10), timeout=0.5)

        assert ws.close_started.is_set()
        assert hub.connection_count == 0
        assert ws not in hub._send_locks

    asyncio.run(scenario())


class SlowTimedWebSocket(BlockingSendWebSocket):
    async def send_json(self, payload):
        self.send_started.set()
        await asyncio.Event().wait()


class FastWebSocket(BlockingSendWebSocket):
    async def send_json(self, payload):
        self.sent.append(payload)


def test_live_hub_broadcast_fans_out_without_waiting_for_slow_peer_timeout():
    async def scenario():
        hub = LiveHub()
        hub.SOCKET_IO_TIMEOUT_SECONDS = 0.08
        slow, fast = SlowTimedWebSocket(), FastWebSocket()
        assert await hub.join(10, slow, 7, 11)
        assert await hub.join(10, fast, 8, 12)

        started = asyncio.get_running_loop().time()
        await asyncio.wait_for(hub.broadcast(10, {"type": "location"}), timeout=0.3)
        elapsed = asyncio.get_running_loop().time() - started

        assert fast.sent == [{"type": "location"}]
        assert slow not in hub.connections.get(10, {})
        assert fast in hub.connections.get(10, {})
        assert elapsed < 0.3
        assert slow not in hub._send_locks
        assert fast in hub._send_locks

    asyncio.run(scenario())


def test_live_hub_closes_multiple_stalled_sockets_concurrently():
    async def scenario():
        hub = LiveHub()
        hub.SOCKET_IO_TIMEOUT_SECONDS = 0.08
        sockets = [BlockingCloseWebSocket() for _ in range(8)]
        for index, ws in enumerate(sockets):
            assert await hub.join(10, ws, 7 + index, 100 + index)

        started = asyncio.get_running_loop().time()
        await asyncio.wait_for(hub.disconnect_circle(10), timeout=0.3)
        elapsed = asyncio.get_running_loop().time() - started

        assert all(ws.close_started.is_set() for ws in sockets)
        assert hub.connection_count == 0
        assert all(ws not in hub._send_locks for ws in sockets)
        assert elapsed < 0.3

    asyncio.run(scenario())

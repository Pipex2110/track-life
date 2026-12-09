import asyncio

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

from wol_agent.status import State, Tracker


class FakeClock:
    def __init__(self):
        self.now = 0.0

    def __call__(self):
        return self.now


def make(config, reachable):
    clock = FakeClock()

    async def probe(_machine):
        return reachable[0]

    tracker = Tracker(config.machine("server"), probe, boot_timeout=120, shutdown_timeout=90,
                      clock=clock, wall_clock=clock)
    return tracker, clock


async def test_plain_states(config):
    reachable = [False]
    tracker, _ = make(config, reachable)
    assert await tracker.state() is State.OFFLINE
    reachable[0] = True
    assert await tracker.state() is State.ONLINE


async def test_booting_until_reachable(config):
    reachable = [False]
    tracker, clock = make(config, reachable)
    tracker.mark_booting()
    clock.now = 30
    assert await tracker.state() is State.BOOTING
    reachable[0] = True
    assert await tracker.state() is State.ONLINE
    reachable[0] = False
    assert await tracker.state() is State.OFFLINE


async def test_booting_times_out(config):
    reachable = [False]
    tracker, clock = make(config, reachable)
    tracker.mark_booting()
    clock.now = 121
    assert await tracker.state() is State.OFFLINE


async def test_shutting_down_until_unreachable(config):
    reachable = [True]
    tracker, clock = make(config, reachable)
    tracker.mark_shutting_down()
    assert await tracker.state() is State.SHUTTING_DOWN
    clock.now = 10
    reachable[0] = False
    assert await tracker.state() is State.OFFLINE


async def test_shutting_down_times_out(config):
    reachable = [True]
    tracker, clock = make(config, reachable)
    tracker.mark_shutting_down()
    clock.now = 91
    assert await tracker.state() is State.ONLINE


async def test_last_change_only_moves_on_transition(config):
    reachable = [True]
    tracker, clock = make(config, reachable)
    await tracker.state()
    assert tracker.last_change == 0
    clock.now = 5
    await tracker.state()
    assert tracker.last_change == 0
    reachable[0] = False
    await tracker.state()
    assert tracker.last_change == 5

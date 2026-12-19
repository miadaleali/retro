"""Check dual-instance, frame-indexed Sega input against a local libretro core.

Usage: python3 tools/sega/check_lockstep.py CORE_LIBRARY ROM [ROM ...]
Runs headless. Both peers start from the same save and have separate core memory.
The simulated transport only carries numbered joypad samples after startup.
"""
import argparse
import ctypes as c
import hashlib
import multiprocessing as mp
import tempfile
from pathlib import Path

FRAMES = 1800
# Bits follow the Android pad layout: arrows, A/B/C, Start, X/Y/Z, Mode.
BUTTON_IDS = (4, 5, 6, 7, 1, 0, 8, 3, 10, 9, 11, 2)
LIBRETRO_BITS = {button: bit for bit, button in enumerate(BUTTON_IDS)}


class GameInfo(c.Structure):
    _fields_ = [('path', c.c_char_p), ('data', c.c_void_p),
                ('size', c.c_size_t), ('meta', c.c_char_p)]


class Core:
    def __init__(self, library, rom, directory):
        self.lib = c.CDLL(str(library))
        self.buttons = (0, 0)
        self.pixel_bytes = 2
        self.video_hash = None
        self.callbacks = []
        self.directory = str(directory).encode()

        def hook(name, result, args, handler):
            signature = c.CFUNCTYPE(result, *args)
            callback = signature(handler)
            self.callbacks.append(callback)
            setter = getattr(self.lib, 'retro_set_' + name)
            setter.argtypes = [signature]
            setter(callback)

        hook('environment', c.c_bool, [c.c_uint, c.c_void_p], self.environment)
        hook('video_refresh', None, [c.c_void_p, c.c_uint, c.c_uint, c.c_size_t], self.video)
        hook('audio_sample', None, [c.c_int16, c.c_int16], lambda *_: None)
        hook('audio_sample_batch', c.c_size_t, [c.c_void_p, c.c_size_t], lambda _, count: count)
        hook('input_poll', None, [], lambda: None)
        hook('input_state', c.c_int16, [c.c_uint] * 4, self.input_state)

        self.lib.retro_get_memory_data.argtypes = self.lib.retro_get_memory_size.argtypes = [c.c_uint]
        self.lib.retro_get_memory_data.restype = c.c_void_p
        self.lib.retro_get_memory_size.restype = c.c_size_t
        self.lib.retro_init()
        self.lib.retro_load_game.argtypes = [c.POINTER(GameInfo)]
        self.lib.retro_load_game.restype = c.c_bool
        data = rom.read_bytes()
        self.rom_buffer = c.create_string_buffer(data)
        self.game = GameInfo(str(rom).encode(), c.cast(self.rom_buffer, c.c_void_p), len(data), None)
        if not self.lib.retro_load_game(c.byref(self.game)):
            raise ValueError(f'Cannot load {rom}')
        for port in (0, 1):
            self.lib.retro_set_controller_port_device(port, 1)
        self.lib.retro_serialize_size.restype = c.c_size_t
        self.lib.retro_serialize.argtypes = self.lib.retro_unserialize.argtypes = [c.c_void_p, c.c_size_t]
        self.lib.retro_serialize.restype = self.lib.retro_unserialize.restype = c.c_bool

    def environment(self, command, data):
        if command in (9, 30, 31):  # system, assets, saves
            c.cast(data, c.POINTER(c.c_char_p))[0] = self.directory
        elif command == 3:  # GET_CAN_DUPE
            c.cast(data, c.POINTER(c.c_bool))[0] = True
        elif command == 10:  # SET_PIXEL_FORMAT
            value = c.cast(data, c.POINTER(c.c_uint))[0]
            if value not in (0, 1, 2):
                return False
            self.pixel_bytes = 4 if value == 1 else 2
        else:
            return False
        return True

    def input_state(self, port, device, index, button):
        if port < 2 and device == 1 and index == 0 and button in LIBRETRO_BITS:
            return (self.buttons[port] >> LIBRETRO_BITS[button]) & 1
        return 0

    def video(self, pixels, width, height, pitch):
        if not pixels:
            return  # core duplicated the previous picture
        # Ignore row padding which can contain unrelated data.
        row_bytes = width * self.pixel_bytes
        if pitch == row_bytes:
            image = c.string_at(pixels, pitch * height)
        else:
            image = b''.join(c.string_at(pixels + row * pitch, row_bytes) for row in range(height))
        self.video_hash = hashlib.sha256(image).digest()

    def save(self):
        size = self.lib.retro_serialize_size()
        state = c.create_string_buffer(size)
        if not size or not self.lib.retro_serialize(state, size):
            raise RuntimeError('Core could not serialize')
        return state.raw

    def ram_digest(self):
        # Serialized native structs can include process-specific callback pointers.
        # Compare emulated work RAM, alongside the full sequence of visible pixels.
        ram = self.lib.retro_get_memory_data(2)  # RETRO_MEMORY_SYSTEM_RAM
        size = self.lib.retro_get_memory_size(2)
        if not ram or not size:
            raise RuntimeError('No system RAM available for comparison')
        return hashlib.sha256(c.string_at(ram, size)).digest()

    def restore(self, state):
        if not self.lib.retro_unserialize(state, len(state)):
            raise RuntimeError('Core could not restore the shared start state')


def sample(seat, frame):
    # Repeated Start pulses pass intro screens and allow player two to join.
    start = 128 if (frame - seat * 13) % 97 < 3 else 0
    direction = (4, 8, 1, 2)[(frame // (51 + seat * 7) + seat) % 4]
    action = (16, 32, 64)[(frame // 87 + seat) % 3] if frame % (19 + seat) < 5 else 0
    return start | direction | action


def transport(seat, link):
    # Distinct bounded jitter in each direction and a deliberate late sample.
    # Both sides have six frames of input lead. Never advance on missing input.
    arrivals = {}
    local, remote = {}, {}
    next_frame = 0
    stalls = 0
    for tick in range(FRAMES + 60):
        if tick < FRAMES:
            local[tick] = sample(seat, tick)
            if link is not None:
                link.send((tick, local[tick]))
                if not link.poll(10):
                    raise RuntimeError('Other controller timed out')
                packet = link.recv()
            else:
                packet = (tick, sample(1 - seat, tick))
            delay = (tick * (seat + 3)) % 6 + seat * 2
            if tick == 600:
                delay += 24
            arrivals.setdefault(tick + delay, []).append(packet)
        remote.update(arrivals.pop(tick, []))
        if tick < 6 or next_frame >= FRAMES:
            continue
        if next_frame not in remote:
            stalls += 1
            continue
        own = local.pop(next_frame)
        other = remote.pop(next_frame)
        masks = (own, other) if seat == 0 else (other, own)
        yield next_frame, masks, stalls
        next_frame += 1
    if next_frame != FRAMES:
        raise RuntimeError('Transport failed to deliver the complete input trace')


def worker(pipe, link, library, rom, seat, mute_second):
    try:
        with tempfile.TemporaryDirectory() as directory:
            core = Core(library, rom, directory)
            # Let the emulated machine finish power-on before taking the shared save.
            for _ in range(120):
                core.lib.retro_run()
            if seat == 0:
                pipe.send(core.save())
            core.restore(pipe.recv())
            frames = hashlib.sha256()
            states = {}
            pictures = set()
            for frame, masks, stalls in transport(seat, link):
                core.buttons = (masks[0], 0) if mute_second else masks
                core.lib.retro_run()
                if core.video_hash is None:
                    raise RuntimeError('No video from the core')
                frames.update(core.video_hash)
                pictures.add(core.video_hash)
                if (frame + 1) % 60 == 0:
                    states[frame + 1] = core.ram_digest()
            pipe.send((frames.hexdigest(), states, len(pictures), stalls))
            core.lib.retro_unload_game()
            core.lib.retro_deinit()
    finally:
        if link is not None:
            link.close()
        pipe.close()


def verify(library, rom):
    ctx = mp.get_context('spawn')
    peers, processes = [], []
    links = ctx.Pipe()
    try:
        # The third process is a negative control: same trace, muted second pad.
        for seat, muted in ((0, False), (1, False), (1, True)):
            parent, child = ctx.Pipe()
            p = ctx.Process(target=worker, args=(child, None if muted else links[seat], library, rom, seat, muted))
            p.start()
            child.close()
            peers.append(parent)
            processes.append(p)
        if not peers[0].poll(30):
            raise RuntimeError('Timed out waiting for initial state')
        start = peers[0].recv()
        for pipe in peers:
            pipe.send(start)
        results = []
        for pipe in peers:
            if not pipe.poll(90):
                raise RuntimeError('Timed out waiting for replay')
            results.append(pipe.recv())
        host, guest, muted = results
        if host[:2] != guest[:2] or min(host[3], guest[3]) == 0:
            raise RuntimeError(f'{rom.name}: the frame/state traces or stall check failed')
        if host[2] < 2 or host[0] == muted[0]:
            raise RuntimeError(f'{rom.name}: test trace did not demonstrate visible P2 input')
        print(f'{rom.name}: {FRAMES} matching pictures, {len(host[1])} matching system-RAM checks, '
              f'{host[3]}/{guest[3]} wait ticks, P2 changed the picture', flush=True)
    finally:
        for link in links:
            link.close()
        for pipe in peers:
            pipe.close()
        for p in processes:
            p.join(2)
            if p.is_alive():
                p.terminate()
                p.join()


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('core', type=Path)
    parser.add_argument('rom', type=Path, nargs='+')
    args = parser.parse_args()
    for path in args.rom:
        verify(args.core.resolve(), path.resolve())

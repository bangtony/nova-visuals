"""Brings a guest into the world of a friend.

Both games come here by themselves, so nobody has to open a port. Each of them shows a ticket that the service has given out
after the owner of the world has approved the visit, and from then on the bytes of one go to the other. WebSocket is only the
wrapping, because every proxy lets it through.

A game that speaks "nova.2" may lose its connection and come back with the same ticket while the visit lasts. Nothing gets lost:
both ends count the bytes and keep what the other one has not confirmed. Its messages begin with one byte: DATA, DONE (how many
bytes have arrived in the game at the other end) and HELLO (how many bytes are here, the first message of a connection).
A game from before that has one connection, and its ticket is good for that one only.
"""
import asyncio
import base64
from collections import deque
import hashlib
import os
import secrets
import threading
import time

PORT = int(os.environ.get("WORLDS_PORT", 18474))
# A ticket that nobody uses, a side that waits for the other one, and a connection without a sign of life. In seconds.
WAIT, SILENCE = 90, 90
# The licence check of a guest can take many seconds without a byte, and some networks drop a connection that is silent for so long.
BEAT = 1
# When a connection of a "nova.2" game counts as lost, and how long the visit waits for it.
LOST, GRACE = 8, 45
MOST = 64
FRAME = 1 << 20
# What may be on the way in one direction.
WINDOW = 1 << 20
LASTING = "nova.2"
DATA, DONE, HELLO = 0, 1, 2
MAGIC = b"258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

doors = {}
living = {}
lock = threading.Lock()


class Side:
    """One of the two games."""
    def __init__(self):
        self.writer = None
        self.lasting = self.greeted = self.came = False
        # Bytes for this game that it has not confirmed, and how many it has.
        self.line = deque()
        self.done = 0
        # Bytes from this game, and how many of them the other one has confirmed.
        self.got = self.passed = 0
        # How often its connection was lost. Only the wait for the last loss may end the visit.
        self.lost = 0
        self.wake, self.room = asyncio.Event(), asyncio.Event()

    def say(self, kind, data):
        if self.writer and not self.writer.is_closing():
            self.writer.write(frame(2, bytes((kind,))+data if self.lasting else data))


class Door:
    """Host and guest of one visit."""
    def __init__(self):
        self.tickets = [secrets.token_urlsafe(32), secrets.token_urlsafe(32)]
        self.sides = [Side(), Side()]
        self.met = self.over = False
        self.until = time.monotonic()+WAIT

    def pass_on(self, me, data):
        """Bytes of one game for the other."""
        own, other = self.sides[me], self.sides[1-me]
        own.got += len(data)
        other.line.append(data)
        if other.greeted:
            other.say(DATA, data)
        other.wake.set()

    def confirm(self, me, done):
        """This game has everything up to here."""
        own, other = self.sides[me], self.sides[1-me]
        if not own.done <= done <= other.got:
            raise ValueError("count")
        while own.line and own.done+len(own.line[0]) <= done:
            own.done += len(own.line.popleft())
        if own.done < done:
            own.line[0] = own.line[0][done-own.done:]
            own.done = done
        other.passed = done
        if other.greeted and other.lasting:
            other.say(DONE, done.to_bytes(8, "big"))
        other.room.set()

    def greet(self, me, there):
        """A connection begins: the game says how much it has, and the rest goes out again."""
        own = self.sides[me]
        at = own.done
        if not at <= there <= self.sides[1-me].got:
            raise ValueError("count")
        own.greeted = True
        own.say(DONE, own.passed.to_bytes(8, "big"))
        for data in own.line:
            if at+len(data) > there:
                own.say(DATA, data[max(0, there-at):])
            at += len(data)

    def end(self):
        """One of them has left, so the visit is over for both."""
        self.over = True
        with lock:
            for ticket in self.tickets:
                doors.pop(ticket, None)
                living.pop(ticket, None)
        for side in self.sides:
            side.wake.set()
            side.room.set()
            if side.writer and not side.writer.is_closing():
                side.writer.write(frame(8))
                side.writer.close()


def door():
    """Any thread. The tickets of the host and of the guest, or None while there are too many visits."""
    with lock:
        now = time.monotonic()
        for ticket, old in list(doors.items()):
            if old.until < now:
                del doors[ticket]
        if len(doors) >= 2*MOST:
            return None
        new = Door()
        for ticket in new.tickets:
            doors[ticket] = new
        return new.tickets


def frame(code, data=b""):
    size = len(data)
    if size < 126:
        head = bytes((128 | code, size))
    elif size < 65536:
        head = bytes((128 | code, 126)) + size.to_bytes(2, "big")
    else:
        head = bytes((128 | code, 127)) + size.to_bytes(8, "big")
    return head+data


async def read(reader):
    """The next frame: what it is, whether its message ends here, and its bytes without the mask."""
    first, second = await reader.readexactly(2)
    size = second & 127
    if first & 0x70 or not second & 128:
        raise ValueError("frame")
    if size > 125:
        size = int.from_bytes(await reader.readexactly(2 if size == 126 else 8), "big")
    if size > FRAME:
        raise ValueError("size")
    mask = await reader.readexactly(4)
    data = await reader.readexactly(size)
    key = (mask*(size//4+1))[:size]
    return first & 15, first & 128, (int.from_bytes(data, "little") ^ int.from_bytes(key, "little")).to_bytes(size, "little")


async def beat(writer):
    """A ping every few seconds. The game answers it by itself."""
    while not writer.is_closing():
        await asyncio.sleep(BEAT)
        writer.write(frame(9))


async def pour(place, me):
    """A game that does not count has what the network has taken. Whoever is slow slows the other one down."""
    own = place.sides[me]
    while not place.over:
        await own.wake.wait()
        own.wake.clear()
        done = place.sides[1-me].got
        await own.writer.drain()
        place.confirm(me, done)

async def once(place, me, reader, writer):
    """A game with one connection. True: the visit ends with it."""
    own = place.sides[me]
    own.greeted = True
    for data in own.line:
        own.say(DATA, data)
    out = asyncio.create_task(pour(place, me))
    try:
        while not place.over:
            code, _, data = await asyncio.wait_for(read(reader), SILENCE)
            if code == 8:
                break
            if code == 9:
                writer.write(frame(10, data))
            elif code in (0, 2) and data:
                place.pass_on(me, data)
                while own.got-own.passed > WINDOW and not place.over:
                    own.room.clear()
                    await own.room.wait()
    finally:
        out.cancel()
    return True


async def again(place, me, reader, writer):
    """One of the connections of a game that counts. True when the game has said goodbye."""
    own = place.sides[me]
    own.say(HELLO, own.got.to_bytes(8, "big"))
    kind, rest = None, b""
    while not place.over:
        code, last, data = await asyncio.wait_for(read(reader), LOST)
        if code == 8:
            return True
        if code == 9:
            writer.write(frame(10, data))
        if code not in (0, 2) or own.writer is not writer:
            continue
        if code == 2:
            if not data:
                raise ValueError("empty")
            kind, rest, data = data[0], b"", data[1:]
        if kind == DATA:
            if data:
                place.pass_on(me, data)
            # The game stops at about one WINDOW by itself, after what it has already read. One that does not is no game.
            if own.got-own.passed > 5*WINDOW:
                raise ValueError("window")
            continue
        rest += data
        if len(rest) > 8:
            raise ValueError("kind")
        if last:
            (place.confirm if kind == DONE else place.greet)(me, int.from_bytes(rest, "big"))
    return True


async def meet(reader, writer):
    head = await reader.readuntil(b"\r\n\r\n")
    fields = {}
    for line in head.decode("latin-1").split("\r\n")[1:]:
        name, _, value = line.partition(":")
        fields[name.strip().lower()] = value.strip()
    ticket = fields.get("authorization", "").removeprefix("Bearer ")
    key = fields.get("sec-websocket-key", "")
    lasting = LASTING in [p.strip() for p in fields.get("sec-websocket-protocol", "").split(",")]
    place = None
    if key and fields.get("upgrade", "").lower() == "websocket":
        with lock:
            place = doors.pop(ticket, None) or lasting and living.get(ticket)
            if place and lasting:
                living[ticket] = place
    if not place:
        writer.write(b"HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
        return
    accept = base64.b64encode(hashlib.sha1(key.encode()+MAGIC).digest())
    writer.write(b"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: "+accept +
                 (b"\r\nSec-WebSocket-Protocol: "+LASTING.encode() if lasting else b"")+b"\r\n\r\n")
    me = place.tickets.index(ticket)
    own, loop = place.sides[me], asyncio.get_running_loop()
    before, own.writer = own.writer, writer
    own.lasting, own.greeted = lasting, False
    if before:
        before.transport.abort()
    if not own.came:
        own.came = True
        place.met = place.sides[1-me].came
        if not place.met:
            loop.call_later(WAIT, lambda: None if place.met or place.over else place.end())
    pulse = asyncio.create_task(beat(writer))
    bye = not lasting
    try:
        bye = await (again if lasting else once)(place, me, reader, writer)
    except ValueError:
        # Nonsense does not get a second chance.
        bye = True
        raise
    finally:
        pulse.cancel()
        if own.writer is writer:
            own.greeted = False
            if bye:
                place.end()
            else:
                own.writer = None
                own.lost += 1
                loop.call_later(GRACE, lambda lost=own.lost: None if own.writer or own.lost != lost or place.over else place.end())


async def serve(reader, writer):
    try:
        writer.transport.set_write_buffer_limits(high=1 << 18)
        await meet(reader, writer)
    except (OSError, EOFError, ValueError, asyncio.TimeoutError, asyncio.LimitOverrunError):
        pass
    finally:
        writer.close()


async def run():
    while True:
        try:
            server = await asyncio.start_server(serve, "127.0.0.1", PORT)
        except OSError:
            # The worker before this one is still closing.
            await asyncio.sleep(1)
            continue
        async with server:
            await server.serve_forever()


def start():
    threading.Thread(target=lambda: asyncio.run(run()), name="worlds", daemon=True).start()

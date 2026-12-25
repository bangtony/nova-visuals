"""Brings a guest into the world of a friend.

Both games come here by themselves, so nobody has to open a port. Each of them shows a ticket that the service has given out
after the owner of the world has approved the visit, and from then on the bytes of one go to the other. A ticket is good for one
connection. WebSocket is only the wrapping, because every proxy lets it through.
"""
import asyncio
import base64
import hashlib
import os
import secrets
import threading
import time

PORT = int(os.environ.get("WORLDS_PORT", 18474))
# A ticket that nobody uses, a side that waits for the other one, and a connection without a sign of life. In seconds.
WAIT, SILENCE = 90, 90
MOST = 64
FRAME = 1 << 20
MAGIC = b"258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

doors = {}
lock = threading.Lock()


class Door:
    """Host and guest of one visit."""
    def __init__(self):
        self.tickets = [secrets.token_urlsafe(32), secrets.token_urlsafe(32)]
        self.sides = [None, None]
        self.both = asyncio.Event()
        self.until = time.monotonic()+WAIT


def door():
    """Any thread. The tickets of the host and of the guest, or None while there are too many visits."""
    with lock:
        now = time.monotonic()
        for ticket, old in list(doors.items()):
            if old.until < now and not old.both.is_set():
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
    """The next frame: what it is, and its bytes without the mask."""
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
    return first & 15, (int.from_bytes(data, "little") ^ int.from_bytes(key, "little")).to_bytes(size, "little")


async def pump(reader, own, other):
    while True:
        code, data = await asyncio.wait_for(read(reader), SILENCE)
        if code == 8:
            return
        if code == 9:
            own.write(frame(10, data))
        elif code in (0, 2) and data:
            other.write(frame(2, data))
            # Whoever is slow slows the other one down, and nothing piles up here.
            await other.drain()


async def meet(reader, writer):
    head = await reader.readuntil(b"\r\n\r\n")
    fields = {}
    for line in head.decode("latin-1").split("\r\n")[1:]:
        name, _, value = line.partition(":")
        fields[name.strip().lower()] = value.strip()
    ticket = fields.get("authorization", "").removeprefix("Bearer ")
    key = fields.get("sec-websocket-key", "")
    with lock:
        place = doors.pop(ticket, None) if key and fields.get("upgrade", "").lower() == "websocket" else None
    if not place:
        writer.write(b"HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
        return
    accept = base64.b64encode(hashlib.sha1(key.encode()+MAGIC).digest())
    writer.write(b"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: "+accept+b"\r\n\r\n")
    mine = place.tickets.index(ticket)
    place.sides[mine] = writer
    if place.sides[1-mine]:
        place.both.set()
    try:
        await asyncio.wait_for(place.both.wait(), WAIT)
        await pump(reader, writer, place.sides[1-mine])
    finally:
        # One of them has left, so the visit is over for both.
        with lock:
            for other in place.tickets:
                doors.pop(other, None)
        for side in place.sides:
            if side and not side.is_closing():
                side.write(frame(8))
                side.close()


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

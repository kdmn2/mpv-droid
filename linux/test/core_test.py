"""Tests for linux/mpv-bridge/core.lua, run with a plain Lua through `lupa`.

    python3 -m venv venv && venv/bin/pip install lupa && venv/bin/python linux/test/core_test.py
"""
import os
import sys

from lupa import LuaRuntime

here = os.path.dirname(os.path.abspath(__file__))
lua = LuaRuntime(unpack_returned_tuples=True)
core = lua.eval(f'dofile("{os.path.join(here, "..", "mpv-bridge", "core.lua")}")')
failures = []


def check(name, actual, expected):
    if actual != expected:
        failures.append(f"{name}: expected {expected!r}, got {actual!r}")


def as_list(value):
    return list(value.values()) if value is not None else []


def teams(title):
    return as_list(core.teams_in(title))


check("teams at", teams("San Francisco 49ers at Los Angeles Chargers"), ["San Francisco 49ers", "Los Angeles Chargers"])
check("teams vs.", teams("Arsenal vs. Chelsea"), ["Arsenal", "Chelsea"])
check("teams @", teams("Lakers @ Celtics"), ["Lakers", "Celtics"])
check("not a game", teams("NFL RedZone"), [])
check("sky sports", teams("Sky Sports F1"), [])

followed = lua.table_from({"49ers": True})
check("match word", core.matches("San Francisco 49ers at Los Angeles Chargers", followed), True)
check("match whole words only", core.matches("Super Bowl 349ers", followed), False)
check("no teams followed", core.matches("A at B", lua.table()), False)
check("phrase", core.matches("San Francisco 49ers at X", lua.table_from({"san francisco 49ers": True})), True)

m3u = """#EXTM3U x-tvg-url="http://h/epg.xml"
#EXTINF:-1 tvg-id="ch-1" tvg-name="A at B" group-title="NFL",A at B
http://h:8788/channel/ch-1.m3u8
#EXTINF:-1 tvg-id="ch-2" tvg-name="A at B" group-title="NFL",A at B
http://h:8788/channel/ch-2.m3u8
#EXTINF:-1 tvg-id="ch-3" tvg-name="C at D" group-title="NFL",C at D
http://h:8788/channel/ch-3.m3u8
"""
entries = core.parse_m3u(m3u)
check("m3u count", len(as_list(entries)), 3)
check("m3u url", entries[1]["url"], "http://h:8788/channel/ch-1.m3u8")
check("m3u title", entries[3]["title"], "C at D")
check("m3u group", entries[3]["group"], "NFL")
deduped = core.dedupe(entries)
check("dedupe", [e["id"] for e in as_list(deduped)], ["ch-1", "ch-3"])

check("xmltv utc", core.xmltv_time("20261222011500 +0000"), 1797902100)
check("xmltv offset", core.xmltv_time("20261222021500 +0100"), 1797902100)
check("xmltv bad", core.xmltv_time("soon"), None)

epg = """<tv><programme start="20261222011500 +0000" stop="20261222051500 +0000" channel="ch-1">
<title>A at B</title></programme>
<programme start="20261223011500 +0000" stop="20261223051500 +0000" channel="ch-1"></programme></tv>"""
times = core.parse_epg(epg)
check("epg first only", times["ch-1"]["start"], 1797902100)
check("epg stop", times["ch-1"]["stop"], 1797902100 + 4 * 3600)

start = 1797902100
os.environ["TZ"] = "UTC"
check("when started", core.when_text(lua.table_from({"start": start, "stop": start + 14400}), start + 41 * 60), "started 41 min ago")
check("when upcoming", core.when_text(lua.table_from({"start": start, "stop": start + 14400}), start - 7200),
      "starts 01:15, in 2 h 00 min")
check("when just began", core.when_text(lua.table_from({"start": start, "stop": start + 14400}), start + 10), None)
check("when over", core.when_text(lua.table_from({"start": start, "stop": start + 14400}), start + 99999), None)
check("when unknown", core.when_text(None, start), None)

games = lua.eval("""{
  { title = "Giants at 49ers", group = "NFL", time = { start = 100, stop = 900 } },
  { title = "Jets at Bills", group = "NFL", time = { start = 100, stop = 900 } },
  { title = "Later game", group = "NFL", time = { start = 5000, stop = 9000 } },
  { title = "Sooner game", group = "NFL", time = { start = 2000, stop = 9000 } },
  { title = "NFL RedZone", group = "NFL" },
}""")
rows = as_list(core.order(games, followed, 500))
check("order", [(r["section"], r["game"]["title"]) for r in rows], [
    ("Following", "Giants at 49ers"),
    ("NFL", "Giants at 49ers"), ("NFL", "Jets at Bills"), ("NFL", "NFL RedZone"),
    ("Upcoming", "Sooner game"), ("Upcoming", "Later game"),
])

check("bridge", dict(core.bridge_channel("http://192.168.64.6:8788/channel/ch-ps-104175.m3u8")),
      {"base": "http://192.168.64.6:8788", "id": "ch-ps-104175"})
check("bridge resilient", core.bridge_channel("https://b.lan/resilient/channel/ch-1.m3u8")["id"], "ch-1")
check("not bridge", core.bridge_channel("http://x/live/a.m3u8"), None)

if failures:
    print("\n".join(failures))
    sys.exit(1)
print("all passed")

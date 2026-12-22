"""Checks what main.lua sends to record a game, with stand-ins for mpv and curl.

    venv/bin/python linux/test/record_test.py
"""
import os
import sys

from lupa import LuaRuntime

here = os.path.dirname(os.path.abspath(__file__))
script_dir = os.path.abspath(os.path.join(here, "..", "mpv-bridge"))
lua = LuaRuntime(unpack_returned_tuples=True)
posts, shown, bindings, replies = [], [], {}, []


def command(spec, callback):
    args = list(spec["args"].values())
    if "POST" in args:
        posts.append(args[args.index("-d") + 1])
        callback(True, lua.table_from({"status": 0, "stdout": replies.pop(0)}))
    else:
        callback(True, lua.table_from({"status": 1, "stdout": ""}))


mp = lua.table_from({
    "get_script_directory": lambda: script_dir,
    "create_osd_overlay": lambda kind: lua.table_from({}),
    "command_native": lambda spec: "/tmp/mpv-bridge-record-test.txt",
    "command_native_async": command,
    "osd_message": lambda text, seconds=None: shown.append(text),
    "add_key_binding": lambda key, name, fn, flags=None: bindings.__setitem__(name, fn),
    "register_event": lambda name, fn: None,
    "add_periodic_timer": lambda seconds, fn: None,
    "get_property": lambda name: {"path": "http://h:1/channel/ch-1.m3u8", "media-title": "A at B"}.get(name),
})
lua.eval("""function(mp, to_json)
  package.loaded["mp"] = mp
  package.loaded["mp.utils"] = { format_json = function(t) return to_json(t.action, t.channelId, t.postRollSec) end }
  package.loaded["mp.options"] = { read_options = function() end }
end""")(mp, lambda action, channel, post: f"{action} {channel} {post}")
lua.execute(open(os.path.join(script_dir, "main.lua")).read())


def record(*answers):
    posts.clear()
    shown.clear()
    replies.extend(answers)
    bindings["bridge-record"]()
    return list(posts), shown[-1]


failures = []
for name, got, expected in [
    ("upcoming", record('{"ok":true,"job":{"state":"scheduled"}}\n200'),
     (["schedule ch-1 1800"], "Recording scheduled on stream-bridge")),
    ("no game times", record('{"ok":false}\n409', '{"ok":true,"job":{"state":"starting"}}\n200'),
     (["schedule ch-1 1800", "record-now ch-1 None"], "Recording started on stream-bridge")),
    ("twice", record('{"ok":true,"duplicate":true,"job":{"state":"scheduled"}}\n200'),
     (["schedule ch-1 1800"], "This game is already being recorded or scheduled")),
    ("off", record('{}\n503'), (["schedule ch-1 1800"], "Recording is switched off on stream-bridge")),
]:
    if got != expected:
        failures.append(f"{name}: expected {expected!r}, got {got!r}")
if failures:
    print("\n".join(failures))
    sys.exit(1)
print("all passed")

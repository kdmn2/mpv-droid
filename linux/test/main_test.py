"""Runs main.lua against the real bridge with a stand-in for mpv.

    BRIDGE=http://192.168.64.6:8788 venv/bin/python linux/test/main_test.py

Needs a reachable stream-bridge. Prints the menu text and checks it.
"""
import os
import subprocess
import sys

from lupa import LuaRuntime

here = os.path.dirname(os.path.abspath(__file__))
bridge = os.environ.get("BRIDGE", "http://192.168.64.6:8788")
script_dir = os.path.abspath(os.path.join(here, "..", "mpv-bridge"))
lua = LuaRuntime(unpack_returned_tuples=True)
shown, bindings, loaded = [], {}, []


def curl(args):
    out = subprocess.run(args, capture_output=True, timeout=40)
    return {"status": out.returncode, "stdout": out.stdout.decode("utf-8", "replace")}


def command_native_async(spec, callback):
    if spec["name"] == "subprocess":
        result = curl(list(spec["args"].values()))
        callback(True, lua.table_from(result))
    return 1


make_overlay = lua.eval("""function(push)
  local o = { data = "" }
  function o:update() push(self.data) end
  function o:remove() push("<closed>") end
  return o
end""")


mp = lua.table_from({
    "get_script_directory": lambda: None,
    "get_script_file": lambda: os.path.join(script_dir, "main.lua"),
    "create_osd_overlay": lambda kind: make_overlay(shown.append),
    "command_native": lambda spec: "/tmp/mpv-bridge-test-teams.txt",
    "command_native_async": command_native_async,
    "osd_message": lambda text, seconds=None: shown.append("OSD: " + text),
    "add_key_binding": lambda key, name, fn, flags=None: bindings.__setitem__(name, fn),
    "add_forced_key_binding": lambda key, name, fn, flags=None: bindings.__setitem__(name, fn),
    "remove_key_binding": lambda name: bindings.pop(name, None),
    "register_event": lambda name, fn: None,
    "add_periodic_timer": lambda seconds, fn: None,
    "get_property": lambda name: None,
    "commandv": lambda *args: loaded.append(list(args)),
})
utils = lua.table_from({"format_json": lambda t: "{}"})
options = lua.table_from({"read_options": lambda opts, name: opts.__setitem__("base_url", bridge)})
lua.eval("""function(mp, utils, options)
  package.loaded["mp"] = mp
  package.loaded["mp.utils"] = utils
  package.loaded["mp.options"] = options
end""")(mp, utils, options)
if os.path.exists("/tmp/mpv-bridge-test-teams.txt"):
    os.remove("/tmp/mpv-bridge-test-teams.txt")

lua.execute(open(os.path.join(script_dir, "main.lua")).read().replace('local mp = require("mp")', 'local mp = require("mp")'))
shown.clear()
bindings["bridge-games"]()
import time
time.sleep(1)
text = shown[-1] if shown else ""
print(text.replace("\\N", "\n"))
if "stream-bridge games" not in text:
    sys.exit("menu did not open")
# Follow a team of the highlighted game, then check it was saved and listed first.
# Move down to the first row that is a game (has two teams); channels like "NFL Network" have none.
for _ in range(30):
    if " at " in shown[-1].split("▶")[1].split("\\N")[0]:
        break
    bindings["bridge-menu-DOWN"]()
bindings["bridge-menu-f"]()
follow = shown[-1].replace("\\N", "\n")
print(follow)
if "Follow teams" not in follow:
    sys.exit("follow list did not open")
bindings["bridge-menu-ENTER"]()
saved = open("/tmp/mpv-bridge-test-teams.txt").read().split("\n")[0]
print("saved:", saved)
if not saved:
    sys.exit("team was not saved")
bindings["bridge-menu-ESC"]()  # back from the follow list
# Search: typing narrows the list, Backspace widens it, Esc returns to the list.
bindings["bridge-menu-/"]()
for c in "nfl":
    bindings["bridge-menu-" + c]()
narrowed = shown[-1].replace("\\N", "\n")
print(narrowed)
if "Search: nfl_" not in narrowed or "Houston" in narrowed:
    sys.exit("search did not narrow the list")
bindings["bridge-menu-BS"]()
if "Search: nf_" not in shown[-1]:
    sys.exit("backspace did not erase")
bindings["bridge-menu-ESC"]()
if "stream-bridge games" not in shown[-1]:
    sys.exit("Esc did not return to the list")
bindings["bridge-menu-ESC"]()
if shown[-1] != "<closed>":
    sys.exit("menu did not close")
print("menu opens, follows a team and closes")

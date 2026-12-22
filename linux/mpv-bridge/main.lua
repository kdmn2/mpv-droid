-- mpv-bridge: pick, follow and record stream-bridge games from mpv.
--
--   g   open the game list        Up/Down, PgUp/PgDn  move       Enter  play
--   f   (in the list) follow a team of the highlighted game       /  search
--   r   (in the list) record the highlighted game on the bridge   u  upcoming on/off
--   F   follow a team of the game now playing     R  record it    Esc  close
--
-- Settings: script-opts/mpv-bridge.conf (see the README).
local mp = require("mp")
local utils = require("mp.utils")
local options = require("mp.options")

-- mpv gives a folder only for directory scripts, so fall back to the file's own path.
local script_dir = mp.get_script_directory()
if not script_dir then
    local file = mp.get_script_file and mp.get_script_file() or debug.getinfo(1, "S").source:gsub("^@", "")
    script_dir = file:match("^(.*)/[^/]*$") or "."
end
package.path = script_dir .. "/?.lua;" .. package.path
local core = require("core")

local opts = {
    base_url = "",          -- e.g. http://192.168.64.6:8788
    refresh_minutes = 5,    -- how often the list is fetched again; 0 = never
    upcoming = true,        -- also list games that have not started
    rows = 16,              -- rows shown in the list
}
options.read_options(opts, "mpv-bridge")

local games = {}            -- { title, group, url, id, time }
local followed = {}         -- set of team names
local seen_titles = nil     -- titles from the previous fetch, to spot new games
local menu = nil            -- the open menu, or nil
local overlay = mp.create_osd_overlay("ass-events")
local teams_file = mp.command_native({ "expand-path", "~~/mpv-bridge-teams.txt" })
local upcoming_tap = { url = nil, at = 0 }

-- ── helpers ────────────────────────────────────────────────────────────────

local function osd(text, seconds)
    mp.osd_message(text, seconds or 4)
end

local function base()
    return (opts.base_url:gsub("/+$", ""))
end

local function ass_escape(text)
    return (text:gsub("\\", "\\\\"):gsub("{", "\\{"):gsub("}", "\\}"))
end

local function load_followed()
    followed = {}
    local file = io.open(teams_file, "r")
    if not file then return end
    for raw in file:lines() do
        local line = core.trim(raw)
        if line ~= "" then followed[line] = true end
    end
    file:close()
end

local function save_followed()
    local file = io.open(teams_file, "w")
    if not file then return osd("Could not save followed teams") end
    local names = {}
    for team in pairs(followed) do names[#names + 1] = team end
    table.sort(names)
    file:write(table.concat(names, "\n"), "\n")
    file:close()
end

--- Fetches [url] with curl; [done] gets the body, or nil on any failure.
local function fetch(url, done, extra)
    local args = { "curl", "-s", "-f", "-m", "20" }
    for _, a in ipairs(extra or {}) do args[#args + 1] = a end
    args[#args + 1] = url
    mp.command_native_async({
        name = "subprocess", args = args, capture_stdout = true, playback_only = false,
    }, function(ok, result)
        if ok and result and result.status == 0 then done(result.stdout) else done(nil) end
    end)
end

local function bridge_of_current()
    return core.bridge_channel(mp.get_property("path"))
end

-- ── the list of games ──────────────────────────────────────────────────────

local function build(playlist, epg)
    local times = epg and core.parse_epg(epg) or {}
    local out = {}
    for _, entry in ipairs(core.dedupe(core.parse_m3u(playlist))) do
        out[#out + 1] = {
            title = entry.title, group = entry.group, url = entry.url, id = entry.id,
            time = times[entry.id],
        }
    end
    return out
end

local function announce_new(fresh)
    if not seen_titles then return end
    for _, game in ipairs(fresh) do
        if not seen_titles[game.title] and core.matches(game.title, followed) then
            local time = game.time
            if not (time and os.time() < time.start) then
                osd("Live now: " .. game.title, 8)
                return
            end
        end
    end
end

local function refresh(done)
    if base() == "" then
        if done then done(false) end
        return
    end
    local list = opts.upcoming and "/playlist-guide.m3u" or "/playlist.m3u"
    fetch(base() .. list, function(playlist)
        if not playlist then
            if done then done(false) end
            return
        end
        local function finish(epg)
            local fresh = build(playlist, epg)
            announce_new(fresh)
            games = fresh
            seen_titles = {}
            for _, game in ipairs(games) do seen_titles[game.title] = true end
            if menu and menu.on_refresh then menu.on_refresh() end
            if done then done(true) end
        end
        if opts.upcoming then fetch(base() .. "/epg.xml", finish) else finish(nil) end
    end)
end

-- ── a simple list menu drawn over the video ────────────────────────────────

local KEYS = { "UP", "DOWN", "PGUP", "PGDWN", "HOME", "END", "ENTER", "ESC", "BS" }

local function render()
    if not menu then return end
    local count = #menu.items
    local rows = math.min(opts.rows, math.max(count, 1))
    if menu.selected < menu.top then menu.top = menu.selected end
    if menu.selected >= menu.top + rows then menu.top = menu.selected - rows + 1 end
    local lines = { "{\\an7\\fs24\\bord2\\1c&HFFFFFF&}" .. ass_escape(menu.title) .. "\\N" }
    if count == 0 then
        lines[#lines + 1] = "{\\fs20}" .. ass_escape(menu.empty or "Nothing to show") .. "\\N"
    end
    for i = menu.top, math.min(count, menu.top + rows - 1) do
        local item = menu.items[i]
        local color = i == menu.selected and "{\\1c&H00D7FF&}" or "{\\1c&HFFFFFF&}"
        local mark = i == menu.selected and "▶ " or "   "
        if item.header then
            lines[#lines + 1] = "{\\fs18\\1c&HB0B0B0&}" .. ass_escape(item.header) .. "\\N"
        else
            lines[#lines + 1] = "{\\fs22}" .. color .. mark .. ass_escape(item.label) ..
                (item.note and ("{\\fs18\\1c&HB0B0B0&}   " .. ass_escape(item.note)) or "") .. "\\N"
        end
    end
    if menu.footer then lines[#lines + 1] = "{\\fs16\\1c&HB0B0B0&}" .. ass_escape(menu.footer) end
    overlay.data = table.concat(lines)
    overlay:update()
end

local function close_menu()
    if not menu then return end
    for _, key in ipairs(KEYS) do mp.remove_key_binding("bridge-menu-" .. key) end
    for key in pairs(menu.extra or {}) do mp.remove_key_binding("bridge-menu-" .. key) end
    menu = nil
    overlay:remove()
end

local function selectable(step)
    local i = menu.selected
    repeat
        i = i + step
        if i < 1 or i > #menu.items then return end
    until not menu.items[i].header
    menu.selected = i
end

local function open_menu(spec)
    close_menu()
    menu = spec
    menu.top = 1
    menu.selected = 1
    while menu.items[menu.selected] and menu.items[menu.selected].header do menu.selected = menu.selected + 1 end
    local function bind(key, fn)
        mp.add_forced_key_binding(key, "bridge-menu-" .. key, fn, { repeatable = true })
    end
    bind("UP", function() selectable(-1); render() end)
    bind("DOWN", function() selectable(1); render() end)
    bind("PGUP", function() for _ = 1, opts.rows do selectable(-1) end render() end)
    bind("PGDWN", function() for _ = 1, opts.rows do selectable(1) end render() end)
    bind("HOME", function() menu.selected = 1; selectable(0 + 0); render() end)
    bind("END", function() menu.selected = #menu.items; render() end)
    bind("ENTER", function()
        local item = menu.items[menu.selected]
        if item and menu.on_select then menu.on_select(item) end
    end)
    bind("ESC", function() if menu.on_back then menu.on_back() else close_menu() end end)
    bind("BS", function()
        if menu.on_backspace then menu.on_backspace()
        elseif menu.on_back then menu.on_back()
        else close_menu() end
    end)
    for key, fn in pairs(menu.extra or {}) do
        mp.add_forced_key_binding(key, "bridge-menu-" .. key, function()
            fn(menu.items[menu.selected])
        end, { repeatable = true })
    end
    render()
end

-- ── actions ────────────────────────────────────────────────────────────────

local open_games, search_menu

local function play(game)
    local time = game.time
    local now = os.time()
    if time and now < time.start then
        -- Not on yet; a second Enter tries anyway.
        if upcoming_tap.url == game.url and now - upcoming_tap.at < 5 then
            upcoming_tap.url = nil
        else
            upcoming_tap = { url = game.url, at = now }
            osd(string.format("This game starts at %s. Press Enter again to try anyway.",
                os.date("%H:%M", time.start)), 5)
            return
        end
    end
    close_menu()
    mp.commandv("loadfile", game.url)
    osd(game.title, 3)
end

--- Posts [body] as JSON; [done] gets the HTTP status (0 when unreachable) and the reply.
local function post(url, body, done)
    mp.command_native_async({
        name = "subprocess", capture_stdout = true, playback_only = false,
        args = { "curl", "-s", "-m", "20", "-w", "\n%{http_code}", "-X", "POST",
            "-H", "Content-Type: application/json", "-d", utils.format_json(body), url },
    }, function(ok, result)
        if not (ok and result and result.status == 0) then return done(0, "") end
        local reply, status = result.stdout:match("^(.*)\n(%d+)%s*$")
        done(tonumber(status) or 0, reply or "")
    end)
end

--- Records a game on the bridge: by its guide times when it has them (from kickoff,
--- or from now, until it ends, plus 30 minutes), otherwise from now.
local function record(game_url, title)
    local channel = core.bridge_channel(game_url)
    if not channel then return osd("This is not a stream-bridge channel") end
    local function send(action, done)
        post(channel.base .. "/api/recordings", {
            action = action, channelId = channel.id, title = title or "",
            postRollSec = action == "schedule" and 1800 or nil,
            requestId = string.format("mpv-%d-%d", os.time(), math.random(1000000)),
        }, done)
    end
    local function report(status, reply)
        if status == 503 then return osd("Recording is switched off on stream-bridge") end
        if status ~= 200 then return osd("Could not record this game") end
        if reply:find('"duplicate"%s*:%s*true') then
            return osd("This game is already being recorded or scheduled")
        end
        if reply:find('"state"%s*:%s*"scheduled"') then return osd("Recording scheduled on stream-bridge") end
        osd("Recording started on stream-bridge")
    end
    send("schedule", function(status, reply)
        if status == 404 or status == 409 then return send("record-now", report) end
        report(status, reply)
    end)
end

--- Follow or unfollow the sides of [title], from a small list.
local function follow_menu(title, back)
    local function items()
        local out = {}
        local names = core.teams_in(title)
        for team in pairs(followed) do
            local listed = false
            for _, name in ipairs(names) do if name:lower() == team:lower() then listed = true end end
            if not listed then names[#names + 1] = team end
        end
        for _, team in ipairs(names) do
            local on = false
            for f in pairs(followed) do if f:lower() == team:lower() then on = f end end
            out[#out + 1] = { label = (on and "✓  " or "○  ") .. team, team = team, on = on }
        end
        return out
    end
    local list = items()
    if #list == 0 then return osd("Pick a game to follow its teams") end
    open_menu({
        title = "Follow teams", items = list, footer = "Enter: follow / stop   Esc: back",
        on_back = function() if back then back() else close_menu() end end,
        on_select = function(item)
            if item.on then followed[item.on] = nil else followed[item.team] = true end
            save_followed()
            local selected = menu.selected
            local spec = menu
            spec.items = items()
            spec.selected = math.min(selected, #spec.items)
            render()
        end,
    })
end

--- Search by typing: every word must appear in the title. Works on any mpv version.
search_menu = function(text)
    local function found()
        local out = {}
        for _, game in ipairs(games) do
            local all = true
            for word in text:lower():gmatch("%S+") do
                if not game.title:lower():find(word, 1, true) then all = false end
            end
            if all then
                out[#out + 1] = { label = game.title, game = game, note = core.when_text(game.time, os.time()) }
            end
        end
        return out
    end
    local extra = {}
    local function typed(char)
        return function() text = text .. char; menu.title = "Search: " .. text .. "_"
            menu.items = found(); menu.selected = 1; menu.top = 1; render() end
    end
    for c in ("abcdefghijklmnopqrstuvwxyz0123456789"):gmatch(".") do
        extra[c] = typed(c)
        extra[c:upper()] = typed(c)
    end
    extra["SPACE"] = typed(" ")
    extra["."] = typed(".")
    extra["-"] = typed("-")
    open_menu({
        title = "Search: " .. text .. "_", items = found(), empty = "No game found",
        footer = "Type to filter   Up/Down: choose   Enter: play   Backspace: erase   Esc: back",
        extra = extra,
        on_select = function(item) if item then play(item.game) end end,
        on_backspace = function()
            text = text:sub(1, -2)
            menu.title = "Search: " .. text .. "_"
            menu.items = found(); menu.selected = 1; menu.top = 1; render()
        end,
        on_back = function() open_games() end,
    })
end

open_games = function()
    local rows = core.order(games, followed, os.time())
    local items, previous = {}, nil
    for _, row in ipairs(rows) do
        if row.section ~= previous then
            items[#items + 1] = { header = row.section }
            previous = row.section
        end
        items[#items + 1] = {
            label = row.game.title, game = row.game,
            note = core.when_text(row.game.time, os.time()),
        }
    end
    local function build_menu()
        return {
            title = "stream-bridge games", items = items,
            empty = base() == "" and "Set base_url in script-opts/mpv-bridge.conf" or "No games listed",
            footer = "Enter: play   f: follow   r: record   /: search   u: upcoming " ..
                (opts.upcoming and "on" or "off") .. "   Esc: close",
            on_select = function(item) if item.game then play(item.game) end end,
            on_refresh = function() open_games() end,
            extra = {
                f = function(item) if item and item.game then follow_menu(item.game.title, open_games) end end,
                r = function(item) if item and item.game then record(item.game.url, item.game.title) end end,
                u = function()
                    opts.upcoming = not opts.upcoming
                    refresh(function() open_games() end)
                end,
                ["/"] = function() search_menu("") end,
            },
        }
    end
    open_menu(build_menu())
end

-- ── why a channel is not playing ───────────────────────────────────────────

local REASONS = {
    upcoming = "This game has not started yet",
    ended = "This game has ended",
    struggling = "The feed is struggling; stream-bridge is trying others",
}

local function explain_failure()
    local channel = bridge_of_current()
    if not channel then return end
    fetch(channel.base .. "/api/channel-health/" .. channel.id, function(reply)
        if not reply then
            -- The bridge answered 404 (an older version) or is not reachable.
            fetch(channel.base .. "/health", function(health)
                osd(health and "Playback failed" or "stream-bridge cannot be reached", 6)
            end)
            return
        end
        local state = reply:match('"state"%s*:%s*"(%a+)"')
        local provider = reply:match('"provider"%s*:%s*"([^"]+)"')
        local text = REASONS[state]
        if text then osd(text .. (provider and (" (" .. provider .. ")") or ""), 6) end
    end)
end

-- ── wiring ─────────────────────────────────────────────────────────────────

mp.register_event("end-file", function(event)
    if event.reason == "error" then explain_failure() end
end)

mp.add_key_binding("g", "bridge-games", function()
    if menu then return close_menu() end
    if base() == "" then
        osd("Set base_url in script-opts/mpv-bridge.conf")
    end
    open_games()
    refresh()
end)

mp.add_key_binding("F", "bridge-follow", function()
    local title = mp.get_property("media-title") or ""
    follow_menu(title)
end)

mp.add_key_binding("R", "bridge-record", function()
    record(mp.get_property("path"), mp.get_property("media-title"))
end)

load_followed()
refresh()
if opts.refresh_minutes > 0 then
    mp.add_periodic_timer(opts.refresh_minutes * 60, function() refresh() end)
end

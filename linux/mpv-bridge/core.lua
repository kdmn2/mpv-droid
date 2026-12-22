-- Logic for the stream-bridge mpv script that does not touch mpv, so it can be
-- tested with a plain Lua. Written for Lua 5.1 / LuaJIT, which mpv uses.
local M = {}

function M.trim(s)
    return (s:gsub("^%s+", ""):gsub("%s+$", ""))
end

function M.normalize(s)
    s = s:lower():gsub("[^%w]+", " ")
    return M.trim(s)
end

local SEPARATORS = { " at ", " vs. ", " vs ", " v ", " @ ", " - ", " – ", " — " }

--- The two sides of "San Francisco 49ers at Los Angeles Chargers"; {} for a channel that is not a game.
function M.teams_in(title)
    local lower = title:lower()
    local best_start, best_end
    for _, sep in ipairs(SEPARATORS) do
        local s, e = lower:find(sep, 1, true)
        if s and (not best_start or s < best_start) then best_start, best_end = s, e end
    end
    if not best_start then return {} end
    local a = M.trim(title:sub(1, best_start - 1))
    local b = M.trim(title:sub(best_end + 1))
    if a == "" or b == "" then return {} end
    return { a, b }
end

--- True when a followed team's words appear, in order, as whole words in the title.
function M.matches(title, followed)
    local words = " " .. M.normalize(title) .. " "
    for team in pairs(followed) do
        local wanted = M.normalize(team)
        if wanted ~= "" and words:find(" " .. wanted .. " ", 1, true) then return true end
    end
    return false
end

--- Entries of an M3U: { id, title, group, url }.
function M.parse_m3u(text)
    local entries, pending = {}, nil
    for raw in (text .. "\n"):gmatch("(.-)\r?\n") do
        local line = M.trim(raw)
        if line:find("^#EXTINF") then
            pending = {
                id = line:match('tvg%-id="([^"]*)"') or "",
                group = line:match('group%-title="([^"]*)"') or "",
                title = M.trim(line:match(",([^,]*)$") or ""),
            }
            if pending.title == "" then pending.title = line:match('tvg%-name="([^"]*)"') or "" end
        elseif line ~= "" and line:sub(1, 1) ~= "#" and pending then
            pending.url = line
            entries[#entries + 1] = pending
            pending = nil
        end
    end
    return entries
end

--- One entry per game: the bridge lists a game once for each feed.
function M.dedupe(entries)
    local seen, out = {}, {}
    for _, entry in ipairs(entries) do
        local key = M.normalize(entry.title)
        if key ~= "" and not seen[key] then
            seen[key] = true
            out[#out + 1] = entry
        end
    end
    return out
end

local function days_from_civil(y, m, d)
    if m <= 2 then y = y - 1 end
    local era = math.floor(y / 400)
    local yoe = y - era * 400
    local mp = (m + 9) % 12
    local doy = math.floor((153 * mp + 2) / 5) + d - 1
    local doe = yoe * 365 + math.floor(yoe / 4) - math.floor(yoe / 100) + doy
    return era * 146097 + doe - 719468
end

--- "20261222011500 +0100" as seconds since the epoch.
function M.xmltv_time(text)
    local y, mo, d, h, mi, s, sign, oh, om =
        text:match("^(%d%d%d%d)(%d%d)(%d%d)(%d%d)(%d%d)(%d%d)%s*([+-]?)(%d?%d?)(%d?%d?)")
    if not y then return nil end
    local t = days_from_civil(tonumber(y), tonumber(mo), tonumber(d)) * 86400
        + tonumber(h) * 3600 + tonumber(mi) * 60 + tonumber(s)
    if sign ~= "" and oh ~= "" then
        local offset = tonumber(oh) * 3600 + (tonumber(om) or 0) * 60
        t = t + (sign == "-" and offset or -offset)
    end
    return t
end

--- Start and end of each channel's first programme: { [id] = { start, stop } }.
function M.parse_epg(xml)
    local times = {}
    for start, stop, id in xml:gmatch('<programme%s+start="([^"]+)"%s+stop="([^"]+)"%s+channel="([^"]+)"') do
        if not times[id] then
            local s, e = M.xmltv_time(start), M.xmltv_time(stop)
            if s and e then times[id] = { start = s, stop = e } end
        end
    end
    return times
end

local function span(seconds)
    local minutes = math.floor(seconds / 60 + 0.5)
    if minutes < 60 then return minutes .. " min" end
    if minutes < 24 * 60 then return string.format("%d h %02d min", math.floor(minutes / 60), minutes % 60) end
    local days = math.floor(minutes / (24 * 60))
    return days .. (days == 1 and " day" or " days")
end

--- A short line about when a game is on; nil when the guide says nothing.
function M.when_text(time, now)
    if not time then return nil end
    if now < time.start then
        return string.format("starts %s, in %s", os.date("%H:%M", time.start), span(time.start - now))
    end
    if now < time.stop and now - time.start >= 60 then
        return "started " .. span(now - time.start) .. " ago"
    end
    return nil
end

--- Games in menu order: followed teams, then live ones, then upcoming by start time.
function M.order(games, followed, now)
    local following, live, upcoming = {}, {}, {}
    for _, game in ipairs(games) do
        local time = game.time
        if time and now < time.start then
            upcoming[#upcoming + 1] = game
        else
            live[#live + 1] = game
            if M.matches(game.title, followed) then following[#following + 1] = game end
        end
    end
    table.sort(upcoming, function(a, b) return a.time.start < b.time.start end)
    local rows = {}
    for _, game in ipairs(following) do rows[#rows + 1] = { game = game, section = "Following" } end
    for _, game in ipairs(live) do rows[#rows + 1] = { game = game, section = game.group ~= "" and game.group or "Live" } end
    for _, game in ipairs(upcoming) do rows[#rows + 1] = { game = game, section = "Upcoming" } end
    return rows
end

--- The address of a bridge channel's id and base, or nil.
function M.bridge_channel(url)
    local base, id = (url or ""):match("^(https?://[^/?#]+)/[%w_]*/?channel/([%w%._%-]+)%.m3u8")
    if not base then
        base, id = (url or ""):match("^(https?://[^/?#]+)/channel/([%w%._%-]+)%.m3u8")
    end
    if base then return { base = base, id = id } end
    return nil
end

return M

--- Talk to a PrintCraft Gantry Monitor that has a wireless modem fitted.
--
--   local screen = require("printcraft.screen")
--   local mon = screen.wrap()            -- or screen.wrap("Greg") for one printer by name
--   local old = term.redirect(mon)        -- now print(), paintutils... draw on the side screen
--   print("Hello from the base!")
--   term.redirect(old)
--
--   screen.status("Greg")   --> status table (same as the printer peripheral's getStatus), or nil
--   screen.control("pause", "Greg")         -- "start", "pause", "resume", "cancel"
--   screen.reset("Greg")                    -- back to the printer's own dashboard
--
-- Uses any wireless (or ender) modem attached to this computer. Channel 7310 unless changed on the
-- monitor's control screen; pass {channel = n} as the last argument to use another.

local CHANNEL = 7310
local W, H = 20, 8

local function modem()
  local m = peripheral.find("modem", function(_, p) return p.isWireless() end)
  if not m then error("No wireless modem attached to this computer", 3) end
  return m
end

local function opts(t) return type(t) == "table" and t or {} end

local function send(msg, channel)
  modem().transmit(channel or CHANNEL, channel or CHANNEL, msg)
end

local M = {}

--- A terminal object for the side screen (use with term.redirect).
function M.wrap(target, options)
  local ch = opts(options).channel or CHANNEL
  local cx, cy = 1, 1
  local fg, bg = colours.white, colours.black
  local blink = false
  local function op(name, ...)
    send({ printcraft = "screen", target = target, op = name, args = { ... } }, ch)
  end
  local t = {}
  function t.write(text) text = tostring(text) op("write", text) cx = cx + #text end
  function t.blit(text, f, b) op("blit", text, f, b) cx = cx + #text end
  function t.clear() op("clear") end
  function t.clearLine() op("clearLine") end
  function t.getCursorPos() return cx, cy end
  function t.setCursorPos(x, y) cx, cy = math.floor(x), math.floor(y) op("setCursorPos", cx, cy) end
  function t.getCursorBlink() return blink end
  function t.setCursorBlink(b) blink = b end
  function t.getSize() return W, H end
  function t.scroll(n) op("scroll", n) end
  function t.isColour() return true end
  t.isColor = t.isColour
  function t.getTextColour() return fg end
  t.getTextColor = t.getTextColour
  function t.setTextColour(c) fg = c op("setTextColour", c) end
  t.setTextColor = t.setTextColour
  function t.getBackgroundColour() return bg end
  t.getBackgroundColor = t.getBackgroundColour
  function t.setBackgroundColour(c) bg = c op("setBackgroundColour", c) end
  t.setBackgroundColor = t.setBackgroundColour
  function t.getPaletteColour(c) return term.native().getPaletteColour(c) end
  t.getPaletteColor = t.getPaletteColour
  function t.setPaletteColour() end
  t.setPaletteColor = t.setPaletteColour
  function t.redirect() end
  function t.current() return t end
  function t.native() return t end
  return t
end

--- Sends a control command and waits (up to 2 s) for the printer's reply.
function M.control(command, target, options)
  local ch = opts(options).channel or CHANNEL
  local m = modem()
  local reply = math.random(20000, 60000)
  m.open(reply)
  m.transmit(ch, reply, { printcraft = "control", target = target, op = command })
  local timer = os.startTimer(2)
  while true do
    local ev, side, c, _, msg = os.pullEvent()
    if ev == "modem_message" and c == reply and type(msg) == "table" and msg.printcraft == "status" then
      m.close(reply)
      return msg.status, msg.ok, msg.name
    elseif ev == "timer" and side == timer then
      m.close(reply)
      return nil
    end
  end
end

function M.status(target, options) return (M.control("status", target, options)) end

--- Hands the side screen back to the printer's own dashboard.
function M.reset(target, options)
  send({ printcraft = "screen", target = target, op = "reset" }, opts(options).channel)
end

return M

-- PrintCraft: the printer's status and controls, laid out like the PrintCraft Phone.
-- Starts by itself on a pocket computer with a Printer Link (see /rom/autorun/printcraft.lua);
-- works on any computer next to a printer too.
--   Click the buttons (advanced) or press S start/resume, P pause, C cancel, N note, Q quit.

local link = peripheral.find("printcraft_link")
local printer = link or peripheral.find("printcraft_printer")
if not printer then
  printError("No printer found.")
  print("Pocket computer: dock it in a printer's monitor to pair it.")
  print("Computer: put it next to a PrintCraft printer.")
  return
end

local w, h = term.getSize()
local colour = term.isColour()
local confirmCancel = false
local note = ""
local buttons = {}

local function c(fg, bg)
  if colour then
    if fg then term.setTextColour(fg) end
    if bg then term.setBackgroundColour(bg) end
  elseif bg then
    term.setBackgroundColour(colours.black)
  end
end

local function at(x, y, text, fg, bg)
  term.setCursorPos(x, y)
  c(fg or colours.white, bg or colours.black)
  term.write(text)
end

local function line(y, text, fg)
  term.setCursorPos(1, y)
  c(fg or colours.white, colours.black)
  term.clearLine()
  term.write(" " .. text:sub(1, w - 2))
end

local function bar(y, frac)
  local inner = w - 2
  local filled = math.floor(inner * math.max(0, math.min(1, frac)) + 0.5)
  term.setCursorPos(2, y)
  c(colours.black, colours.lime)
  term.write(string.rep(" ", filled))
  c(colours.black, colours.cyan)
  term.write(string.rep(" ", inner - filled))
  c(colours.white, colours.black)
end

local function button(x, y, label, fg, bg, id)
  at(x, y, " " .. label .. " ", fg, bg)
  buttons[#buttons + 1] = { x = x, y = y, w = #label + 2, id = id }
end

local stateColour = {
  printing = colours.lime, paused = colours.yellow, swapping = colours.yellow, finished = colours.lightBlue,
  failed = colours.red, idle = colours.lightGrey, heating = colours.orange, leveling = colours.orange,
}
local stateName = {
  printing = "Printing", paused = "Paused", swapping = "Changing filament", finished = "Finished",
  failed = "Failed", idle = "Idle", heating = "Heating", leveling = "Levelling the bed",
}

local function wrap(text, width)
  local out = {}
  while #text > 0 do
    out[#out + 1] = text:sub(1, width)
    text = text:sub(width + 1)
  end
  return out
end

local function draw()
  buttons = {}
  c(colours.white, colours.black)
  term.clear()
  -- the handset's top bar
  term.setCursorPos(1, 1)
  c(colours.black, colours.grey)
  term.clearLine()
  at(2, 1, "PrintCraft", colours.orange, colours.grey)
  c(colours.white, colours.black)

  local name = "Printer"
  if link then
    local info = link.getPrinter()
    if info and info.name ~= "" then name = info.name end
    if not link.isConnected() then
      line(3, name, colours.white)
      line(5, "Out of reach -", colours.red)
      line(6, "the printer's chunk", colours.red)
      line(7, "isn't loaded.", colours.red)
      button(w - 7, h, "Quit", colours.white, colours.grey, "quit")
      return
    end
  end
  local ok, s = pcall(printer.getStatus)
  if not ok then
    line(3, tostring(s), colours.red)
    button(w - 7, h, "Quit", colours.white, colours.grey, "quit")
    return
  end
  line(3, name, colours.white)
  line(5, stateName[s.state] or s.state, stateColour[s.state] or colours.white)
  line(6, s.job or "-", colours.lightBlue)
  local pct = s.percent or 0
  bar(8, pct / 100)
  line(9, string.format("%.1f%%  (%d / %d)", pct, s.progress or 0, s.total or 0), colours.lightGrey)
  line(11, string.format("Nozzle %d / %d C", math.floor(s.temperature or 0), s.targetTemperature or 0), colours.lightGrey)
  line(12, string.format("Bed    %d / %d C", math.floor(s.bedTemperature or 0), s.bedTarget or 0), colours.lightGrey)
  local msg = note ~= "" and note or (s.message or "")
  local y = 14
  for _, part in ipairs(wrap(msg, w - 2)) do
    if y > h - 3 then break end
    line(y, part, colours.yellow)
    y = y + 1
  end
  -- the buttons, like the phone's
  local by = h - 2
  local running = s.state == "printing" or s.state == "heating" or s.state == "leveling" or s.state == "swapping"
  button(2, by, s.state == "paused" and "Resume" or "Start", colours.white, colours.green, "start")
  button(11, by, "Pause", colours.white, running and colours.orange or colours.grey, "pause")
  button(19, by, confirmCancel and "Sure?" or "Cancel", colours.white, colours.red, "cancel")
  if link and link.hasScreen() then
    button(2, h, "Note", colours.white, colours.blue, "note")
  end
  button(w - 7, h, "Quit", colours.white, colours.grey, "quit")
end

local function act(id)
  local ok, err = true, nil
  if id == "start" then
    confirmCancel = false
    ok, err = pcall(printer.start)
  elseif id == "pause" then
    confirmCancel = false
    ok, err = pcall(printer.pause)
  elseif id == "cancel" then
    if confirmCancel then
      ok, err = pcall(printer.cancel)
      confirmCancel = false
    else
      confirmCancel = true
    end
  elseif id == "note" and link then
    term.setCursorPos(1, h)
    c(colours.white, colours.black)
    term.clearLine()
    term.write("Note: ")
    local text = read()
    if text and #text > 0 then ok, err = pcall(link.postNote, text) end
  elseif id == "quit" then
    return false
  end
  note = ok and "" or tostring(err)
  return true
end

local keymap = { [keys.s] = "start", [keys.p] = "pause", [keys.c] = "cancel", [keys.n] = "note", [keys.q] = "quit" }

local timer = os.startTimer(0.5)
draw()
while true do
  local ev, a, x, y = os.pullEvent()
  local id
  if ev == "timer" and a == timer then
    timer = os.startTimer(0.5)
  elseif ev == "key" then
    id = keymap[a]
    if confirmCancel and a == keys.y then id = "cancel" end
  elseif ev == "mouse_click" then
    for _, b in ipairs(buttons) do
      if y == b.y and x >= b.x and x < b.x + b.w then id = b.id end
    end
  elseif ev == "peripheral_detach" then
    printer = peripheral.find("printcraft_link") or peripheral.find("printcraft_printer")
    if not printer then break end
  end
  if id and not act(id) then break end
  draw()
end
c(colours.white, colours.black)
term.clear()
term.setCursorPos(1, 1)
print("PrintCraft closed. Type 'printcraft' to open it again.")

-- print3d: send G-code from a floppy disk (or any file) to a PrintCraft 3D printer.
-- Usage:
--   print3d <file> [--start] [--wait]   load a G-code file (e.g. disk/benchy.gcode)
--   print3d start | pause | resume | cancel | unload
--   print3d status                       show printer status
--   print3d spools                       list loaded filament
--   print3d watch                        live progress until the print finishes
--   print3d samples                      list built-in sample shapes
--   print3d temp <nozzle> [bed]          set target temperatures (0 = off)
--   print3d speed silent|standard|sport|ludicrous
--   print3d level                        run auto bed levelling (Industrial / Tool Changer)
--   print3d parts                        nozzle / hot-end / plate health
--   print3d sample <name> [--start]      load a built-in sample (cube, sphere, house, rainbow...)

local args = { ... }

local printer = peripheral.find("printcraft_printer")
if not printer then
  printError("No PrintCraft printer attached. Place the computer (or a wired modem) next to a printer.")
  return
end

local function usage()
  print("Usage:")
  print("  print3d <file> [--start] [--wait]")
  print("  print3d start|pause|resume|cancel|unload")
  print("  print3d status | spools | watch")
  print("  print3d samples | sample <name> [--start]")
end

local function hex(c)
  return string.format("#%06X", c or 0)
end

local function showStatus()
  local s = printer.getStatus()
  local info = printer.getInfo()
  print(("Printer: %s, %s nozzle (%d^3 of max %d^3), max %dC"):format(info.tier,
    info.nozzle > 0 and (info.nozzle .. "mm") or "no", info.resolution, info.maxResolution, info.maxNozzleTemp))
  print(("State:   %s%s"):format(s.state, s.problem ~= "none" and (" [" .. s.problem .. "]") or ""))
  print(("Nozzle:  %.0fC / %dC   Bed: %.0fC / %dC"):format(s.temperature, s.targetTemperature, s.bedTemperature, s.bedTarget))
  print(("Speed:   %s   Power: %d / %d E   Adhesion: %d%%"):format(s.speed, s.energy, s.energyCapacity, s.firstLayerQuality))
  if s.job then
    print(("Job:     %s  %d/%d (%.1f%%)"):format(s.job, s.progress, s.total, s.percent))
  else
    print("Job:     none")
  end
  if s.message and s.message ~= "" then print("Message: " .. s.message) end
end

local function bar(pct, width)
  local filled = math.floor(width * pct / 100 + 0.5)
  return "[" .. string.rep("=", filled) .. string.rep(" ", width - filled) .. "]"
end

local function watch()
  local w = term.getSize()
  local _, y = term.getCursorPos()
  while true do
    local s = printer.getStatus()
    term.setCursorPos(1, y)
    term.clearLine()
    local label = s.job or "-"
    term.write(("%s %s %5.1f%% %3.0fC"):format(label:sub(1, 10), bar(s.percent, math.max(5, w - 30)), s.percent, s.temperature))
    if s.state == "idle" then
      print()
      print(s.message ~= "" and s.message or "Printer idle.")
      return
    end
    if s.problem ~= "none" then
      term.setCursorPos(1, y + 1)
      term.clearLine()
      term.write("! " .. s.problem)
    end
    sleep(0.5)
  end
end

local function loadFile(path, doStart, doWait)
  local resolved = shell.resolve(path)
  if not fs.exists(resolved) or fs.isDir(resolved) then
    printError("File not found: " .. path)
    return
  end
  local h = fs.open(resolved, "r")
  local text = h.readAll()
  h.close()
  local name = fs.getName(resolved):gsub("%.gcode$", ""):gsub("%.gco$", ""):gsub("%.g$", "")
  print(("Sending %s (%d bytes)..."):format(name, #text))
  if not printer.loadGcode(name, text) then
    printError(printer.getMessage())
    return
  end
  while printer.isLoading() do sleep(0.25) end
  local status = printer.getStatus()
  if not status.job or status.job ~= name then
    printError(printer.getMessage())
    return
  end
  print(("Loaded: %d voxels"):format(status.total))
  if doStart then
    if printer.start() then print("Printing started.") else printError("Could not start: " .. printer.getStatus().problem) end
    if doWait then watch() end
  end
end

local cmd = args[1]
if not cmd then usage() return end

if cmd == "status" then showStatus()
elseif cmd == "spools" then
  for _, s in ipairs(printer.getSpools()) do
    if s.grams then
      print(("T%d %-5s %s %4dg (%s)"):format(s.tool, s.material, hex(s.color), s.grams, s.source))
    else
      print(("T%d %s (%s)"):format(s.tool, s.material, s.source))
    end
  end
elseif cmd == "start" or cmd == "resume" then print(printer.start() and "OK" or "Could not start")
elseif cmd == "pause" then print(printer.pause() and "Paused" or "Not printing")
elseif cmd == "cancel" then print(printer.cancel() and "Cancelled" or "Nothing to cancel")
elseif cmd == "unload" then print(printer.unload() and "Unloaded" or "Printer busy")
elseif cmd == "watch" then watch()
elseif cmd == "temp" then
  local n, b = tonumber(args[2]), tonumber(args[3])
  if not n then printError("Usage: print3d temp <nozzle> [bed]") return end
  printer.setNozzleTemp(n)
  if b then printer.setBedTemp(b) end
  print("OK")
elseif cmd == "speed" then
  printer.setSpeed(args[2] or "standard")
  print("Speed: " .. printer.getStatus().speed)
elseif cmd == "level" then
  print(printer.autoLevel() and "Levelling..." or "This printer must be levelled by hand (Maintenance tab)")
elseif cmd == "parts" then
  local m = printer.getMaintenance()
  for _, k in ipairs({ "nozzle", "hotend", "plate" }) do
    local p = m[k]
    print(("%-7s %s"):format(k, p.installed and (p.name .. " " .. p.health .. "%") or "MISSING"))
  end
  print("Bed levelled: " .. tostring(m.levelled) .. "   prints: " .. m.printsDone)
elseif cmd == "samples" then
  print(table.concat(printer.listSamples(), ", "))
elseif cmd == "sample" then
  local id = args[2]
  if not id then printError("Usage: print3d sample <name>") return end
  if not printer.loadSample(id) then printError(printer.getMessage()) return end
  while printer.isLoading() do sleep(0.25) end
  local s = printer.getStatus()
  if not s.job then printError(printer.getMessage()) return end
  print(("Loaded %s: %d voxels"):format(s.job, s.total))
  for i = 3, #args do
    if args[i] == "--start" or args[i] == "--wait" then
      if printer.start() then print("Printing started.") else printError("Could not start: " .. printer.getStatus().problem) end
      if args[i] == "--wait" then watch() end
    end
  end
else
  local doStart, doWait = false, false
  for i = 2, #args do
    if args[i] == "--start" then doStart = true end
    if args[i] == "--wait" then doStart = true doWait = true end
  end
  loadFile(cmd, doStart, doWait)
end

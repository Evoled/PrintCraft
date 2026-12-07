-- PrintCraft: a pocket computer with a Printer Link opens the printer screen when it starts up.
-- Quit it (Q) to get the normal shell. Make a file called ".printcraft_noautorun" to stop this.
if pocket and peripheral.find("printcraft_link") and not fs.exists("/.printcraft_noautorun") then
  shell.run("printcraft")
end

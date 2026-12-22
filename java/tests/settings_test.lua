boot()
assert(actual==27 and writes>0, "load persisted ModOptions")
tick()
assert(actual==31 and saved==31, "healthy VP sync")
OldPointBridge.settingsChanged=function() polls=polls+1; error("missing SettingsWindow") end
local before=writes
for i=1,1000 do tick() end
assert(polls==2 and updates==1001, "failed menu must not stop other callbacks")
opts.hiddenWallOpacity:setValue(17)
opts.apply()
PZAPI.ModOptions:save()
assert(actual==17 and saved==17 and writes==before, "ModOptions remains independent")

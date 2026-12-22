local tries=0
OldPointBridge.settingsNumber=function() tries=tries+1; error("missing LiveSettings") end
boot()
for i=1,1000 do tick() end
assert(tries==1 and polls==0 and writes==0 and actual==27 and updates==1000)

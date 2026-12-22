function require() end
function getText(k) return k end
Events = setmetatable({}, {__index=function() return {Add=function() end} end})
Events.OnGameBoot = {Add=function(f) boot=f end}
Events.OnTick = {Add=function(f) tick=f end}
Mouse = {MMB=2}
function getSpecificPlayer() return nil end
opts = {}
PZAPI = {ModOptions={}}
function PZAPI.ModOptions:create() return opts end
function PZAPI.ModOptions:load() opts.hiddenWallOpacity:setValue(27) end
function PZAPI.ModOptions:save() saved=opts.hiddenWallOpacity:getValue() end
function opts:addSlider(id,name,min,max,step,default)
    local o={id=id,name=name,type="slider",min=min,max=max,step=step,value=default,
        getValue=function(self) return self.value end,
        setValue=function(self,x) self.value=x end,addItem=function() end}
    opts[id]=o
    return o
end
opts.addTickBox=opts.addSlider
opts.addComboBox=opts.addSlider
opts.addKeyBind=opts.addSlider
polls, updates, writes = 0, 0, 0
OldPointBridge = {
    setHiddenWallOpacity=function(v) actual=v end,
    settingsTabs=function() end, settingsToggle=function() end, settingsNumber=function() end,
    settingsPut=function() writes=writes+1 end,
    settingsChanged=function() polls=polls+1; return true end,
    settingsGet=function(id) if id=="hiddenWallOpacity" then return 31 end end,
    updateAutomaticCamera=function() updates=updates+1 end
}

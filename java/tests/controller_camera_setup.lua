-- Exercise left-stick camera mode with the shoulder button released.
OldPointPadCameraLB = false
JoypadButton = { LeftBump = { isDown = function() return false end } }
function require() end
local function event() return { Add = function(f) tick = f end } end
Events = { OnTickEvenPaused = event(), OnGameStart = { Add = function() end } }
Joypad = { LStickButton = 8, XButton = 2, YButton = 3, BButton = 1, Texture = {} }
pad = { player = 0, id = 0, isActive = true }
JoypadState = { players = { pad } }
overhead, connected, held, paused, time = true, true, true, false, 1000
active, buttons, samples, nativeDisplays = false, true, 0, 0
player = { auto = true, sneak = false, sit = false }
function player:isDead() return false end
function player:getVehicle() return nil end
function player:isAutoWalk() return self.auto end
function player:setAutoWalk(v) self.auto = v end
function player:isSneaking() return self.sneak end
function player:setSneaking(v) self.sneak = v end
function player:isSitOnGround() return self.sit end
function player:isCurrentState() return self.sit end
function player:reportEvent(e) assert(e == 'EventSitOnGround'); self.sit = true end
function player:StopAllActionQueue() end
function player:setVariable(k,v) if k == 'forceGetUp' then self.sit = false end end
function player:getPlayerNum() return 0 end
function player:setJoypadIgnoreAimUntilCentered(v) self.ignoreAim = v end
PlayerSitOnGroundState = { instance = function() return {} end }
function getSpecificPlayer() return player end
function isJoypadConnected() return connected end
function isJoypadLeftStickButtonPressed() return held end
function getTimestampMs() return time end
function isGamePaused() return paused end
function getFocusForPlayer() return focus end
function setJoypadFocus(n,f) focus = f end
function setPlayerButtonsActive(n,v) buttons = v end
function getCore() return { getOptionEnableLeftJoystickRadialMenu = function() return true end } end
function getPlayerRadialMenu() return { isReallyVisible = function() return false end } end
function getPlayerScreenWidth() return 1920 end
function getPlayerScreenHeight() return 1080 end
function getPlayerScreenLeft() return 0 end
function getPlayerScreenTop() return 0 end
function getText(k) assert(string.sub(k,1,12) == 'UI_OldPoint_'); return k end
function getTextManager() return { MeasureStringX = function(self,font,str) return #str * 7 end } end
function getTexture(s) return s end
function getJoypadAimingAxisX() return .5 end
function getJoypadAimingAxisY() return -.1 end
UIFont = { Small = 1, Medium = 2 }
OldPointBridge = {
    topDownActive = function() return overhead end,
    setControllerCameraPanel = function(v) active = v end,
    controllerCameraPanelActive = function() return active and overhead end,
    updateControllerCameraPanel = function(x,y) assert(x == .5 and y == -.1); samples = samples + 1 end,
}
ISPanelJoypad = {}
function ISPanelJoypad:derive() local c = {}; setmetatable(c,{__index=self}); c.__index=c; return c end
function ISPanelJoypad:new(x,y,w,h) return setmetatable({x=x,y=y,width=w,height=h},self) end
function ISPanelJoypad:initialise() end
function ISPanelJoypad:addToUIManager() self.shown = true end
function ISPanelJoypad:removeFromUIManager() self.shown = false end
function ISPanelJoypad:drawRect() end
function ISPanelJoypad:drawLine() end
function ISPanelJoypad:drawTextureScaledAspect() end
function ISPanelJoypad:drawText() end
function ISPanelJoypad:drawTextCentre() end
ISButtonPrompt = { update = function() nativeDisplays = nativeDisplays + 1 end }

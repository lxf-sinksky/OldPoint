-- Overhead furniture mode works like vanilla.
--
-- Viewpoint turns the sidebar's Pick up / Place / Rotate / Scrap / Repair popup
-- into its own furniture mode, which acts through its item menu. That menu is
-- hidden in the overhead view, so those modes did nothing there. Overhead, the
-- popup opens vanilla's moveable cursor again. Viewpoint's building pipeline
-- already drives that cursor from the overhead mouse.

local MODES = { "pickup", "place", "rotate", "scrap", "repair" }

local function overhead()
    return OldPointBridge and OldPointBridge.topDownActive()
end

-- Vanilla ISMoveablesIconPopup:onMouseUp, with the icon width read from the popup.
local function vanillaClick(self, x)
    local playerID = self.owner.chr:getPlayerNum()
    local drag = getCell():getDrag(playerID)
    local cursor = drag and drag.isMoveableCursor and drag or nil
    local index = math.floor(x / (self.width / (#MODES + 1)))
    if index <= 0 then
        if cursor then cursor:exitCursor() end
        return
    end
    local mode = MODES[index]
    if not mode then return end
    if not cursor then
        cursor = ISMoveableCursor:new(self.owner.chr)
        getCell():setDrag(cursor, cursor.player)
    end
    cursor:setMoveableMode(mode)
    self:setVisible(false)
    return true
end

local installed = false

-- Install after every OnGameStart handler, so this wraps Viewpoint's wrapper.
local function install()
    Events.OnTick.Remove(install)
    if installed or not ISMoveablesIconPopup or not ISMoveableCursor then return end
    installed = true
    local onMouseUp = ISMoveablesIconPopup.onMouseUp
    ISMoveablesIconPopup.onMouseUp = function(self, x, y)
        if overhead() then return vanillaClick(self, x) end
        return onMouseUp(self, x, y)
    end
end

Events.OnGameStart.Add(function()
    Events.OnTick.Add(install)
end)

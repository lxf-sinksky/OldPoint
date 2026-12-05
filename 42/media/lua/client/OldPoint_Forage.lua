-- Overhead search (foraging) mode looks like vanilla.
--
-- Vanilla shows search mode by blurring, desaturating and darkening the screen
-- outside the search radius. Viewpoint turns that screen effect off in its views, so overhead
-- there was no sign that search mode was on. Send the search state to OldPoint,
-- which draws the same effect around the player in the overhead view.

local function overhead()
    return OldPointBridge and OldPointBridge.topDownActive()
end

local sent = false

Events.OnTick.Add(function()
    if not OldPointBridge or not OldPointBridge.setSearchOverlay then return end
    local player = getSpecificPlayer(0)
    local manager = player and ISSearchManager and ISSearchManager.players and ISSearchManager.players[player]
    local on = overhead() and manager ~= nil and (manager.isSearchMode or manager.isEffectOverlay) or false
    if not on then
        if sent then
            OldPointBridge.setSearchOverlay(false, 0, 0, 0, 0)
            sent = false
        end
        return
    end
    local values = manager.overlayValues or {}
    OldPointBridge.setSearchOverlay(true, tonumber(manager.radius) or 0, tonumber(values.darkness) or 0.1,
        tonumber(values.desaturation) or 0, tonumber(values.blur) or 0)
    sent = true
end)

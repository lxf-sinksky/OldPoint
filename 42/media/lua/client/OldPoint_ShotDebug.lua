-- Leave other mods' event registrations untouched during normal gameplay.
local activeHooks

function OldPointSetUnlimitedAmmo(enabled)
    enabled = enabled and not isClient()
    if enabled == (activeHooks ~= nil) then return end
    if not enabled then
        local hooks = activeHooks
        activeHooks = nil
        if ISReloadWeaponAction.canShoot == hooks.check then
            ISReloadWeaponAction.canShoot = hooks.canShoot
        end
        for _, entry in ipairs(hooks) do
            entry.event.Remove(entry.wrapper)
            entry.event.Add(entry.original)
        end
        return
    end

    require "TimedActions/ISReloadWeaponAction"
    local action = ISReloadWeaponAction
    if not action or not action.canShoot or not action.onShoot or not action.OnPlayerAttackFinished then return end
    local hooks = {canShoot = action.canShoot}
    local function unlimited(player, weapon)
        return activeHooks == hooks and player == getPlayer() and weapon and weapon:isRanged()
    end
    hooks.check = function(player, weapon)
        if unlimited(player, weapon) then
            return not (weapon:isSelectFire() and weapon:getFireMode() == "Safe")
        end
        return hooks.canShoot(player, weapon)
    end
    local function wrap(event, original)
        local function wrapper(player, weapon, ...)
            if not unlimited(player, weapon) then return original(player, weapon, ...) end
        end
        event.Remove(original)
        event.Add(wrapper)
        table.insert(hooks, {event = event, original = original, wrapper = wrapper})
    end
    activeHooks = hooks
    action.canShoot = hooks.check
    wrap(Events.OnWeaponSwingHitPoint, action.onShoot)
    wrap(Events.OnPlayerAttackFinished, action.OnPlayerAttackFinished)
end

local entries = {}
local serial = 0
Events.OnGameStart.Add(function()
    entries = {}
    serial = 0
end)

Events.OnPostUIDraw.Add(function()
    if not OldPointShotLogEnabled or not OldPointBridge or not OldPointBridge.pollShotLog then
        if #entries > 0 then entries = {} end
        return
    end
    local now = getTimestampMs()
    local result = OldPointBridge.pollShotLog()
    while result do
        serial = serial + 1
        if #entries == 5 then table.remove(entries, 1) end
        if result == "" then result = getText("UI_OldPoint_ShotUnknown") end
        entries[#entries + 1] = {time = now, text = getText("UI_OldPoint_ShotLabel") .. " #" .. serial .. "  " .. result}
        result = OldPointBridge.pollShotLog()
    end
    while entries[1] and now - entries[1].time >= 4500 do table.remove(entries, 1) end
    if #entries == 0 then return end
    local text = getTextManager()
    local x = math.floor(getCore():getScreenWidth() * 0.055)
    local y = math.floor(getCore():getScreenHeight() * 0.22)
    for _, entry in ipairs(entries) do
        local alpha = math.min(1, (4500 - now + entry.time) / 1000)
        text:DrawString(UIFont.Medium, x + 1, y + 1, entry.text, 0, 0, 0, alpha)
        text:DrawString(UIFont.Medium, x, y, entry.text, 1, 0.96, 0.84, alpha)
        y = y + text:getFontHeight(UIFont.Medium) + 4
    end
end)

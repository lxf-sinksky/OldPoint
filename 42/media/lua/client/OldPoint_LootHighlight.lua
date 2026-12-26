-- Report the loot window's selected container to OldPoint, so the overhead view can
-- outline it like vanilla tints it (mouse wheel or container buttons).
require "ISUI/ISInventoryPage"

-- Proximity Inventory shows every nearby container as one "proxInv" container and tints each of
-- them in vanilla. Send them all, so the overhead view can outline them all.
local sentExtras = false
local function reportExtras(page)
    if not OldPointBridge.beginLootContainers then return end
    local proximity = not page.isCollapsed and page.inventory and page.inventory:getType() == "proxInv"
        and page.backpacks
    if not proximity and not sentExtras then return end
    OldPointBridge.beginLootContainers()
    if proximity then
        for i = 1, #page.backpacks do
            local container = page.backpacks[i].inventory
            local parent = container and container ~= page.inventory and page:getContainerParent(container)
            if parent and not instanceof(parent, "IsoPlayer") then
                OldPointBridge.addLootContainer(parent)
            end
        end
    end
    OldPointBridge.endLootContainers()
    sentExtras = proximity and true or false
end

local function report(page)
    if not OldPointBridge or not OldPointBridge.setLootContainer then return end
    if page.onCharacter or page.player ~= 0 then return end
    local object = nil
    if not page.isCollapsed and page.inventory then
        object = page:getContainerParent(page.inventory)
        if object and instanceof(object, "IsoPlayer") then object = nil end
    end
    OldPointBridge.setLootContainer(object)
    reportExtras(page)
end

local original = ISInventoryPage.updateContainerHighlight
function ISInventoryPage:updateContainerHighlight(...)
    local result = original(self, ...)
    report(self)
    return result
end

Events.OnPlayerDeath.Add(function(player)
    if OldPointBridge and OldPointBridge.setLootContainer and player and player:getPlayerNum() == 0 then
        OldPointBridge.setLootContainer(nil)
        if sentExtras and OldPointBridge.beginLootContainers then
            OldPointBridge.beginLootContainers()
            OldPointBridge.endLootContainers()
            sentExtras = false
        end
    end
end)

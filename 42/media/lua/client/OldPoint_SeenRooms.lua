-- Keeps the rooms "Hide unvisited rooms" has revealed in the player's save, so they stay revealed after a reload.
local KEY = "OldPointSeenRooms"

local function loadSeenRooms()
    if not (OldPointBridge and OldPointBridge.loadSeenRooms) then return end
    local player = getPlayer()
    local saved = player and player:getModData()[KEY]
    OldPointBridge.loadSeenRooms(type(saved) == "string" and saved or "")
end

local function saveSeenRooms()
    if not (OldPointBridge and OldPointBridge.seenRooms) then return end
    local player = getPlayer()
    if player then
        player:getModData()[KEY] = OldPointBridge.seenRooms()
    end
end

Events.OnGameStart.Add(loadSeenRooms)
Events.OnSave.Add(saveSeenRooms)

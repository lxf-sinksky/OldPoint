require "PZAPI/ModOptions"

local function textOrFallback(key, fallback)
    local value = getText(key)
    return value and value ~= key and value or fallback
end

local options = PZAPI.ModOptions:create("OldPoint", textOrFallback("UI_OldPoint_Name", "OldPoint"))
local enterOverheadKey = options:addKeyBind(
    "enterOverheadRemembered", textOrFallback("UI_OldPoint_EnterOverhead", "Toggle overhead (remember distance, rotation and previous mode)"), 0,
    textOrFallback("UI_OldPoint_EnterOverheadHelp", "Restore your last overhead distance and rotation for this session; press again to remember the view and return to the previous first-person, third-person or vanilla mode. Unbound by default.")
)
local resetOverheadKey = options:addKeyBind(
    "resetOverheadOrientation", textOrFallback("UI_OldPoint_ResetOverhead", "Reset overhead orientation and angle"), 0,
    textOrFallback("UI_OldPoint_ResetOverheadHelp", "In overhead view, restore vanilla orientation using the configured camera elevation. Unbound by default.")
)
local rotationControl = options:addComboBox(
    "cameraControlMode", textOrFallback("UI_OldPoint_CameraControlMode", "Camera rotation control"),
    textOrFallback("UI_OldPoint_CameraControlHelp", "Choose mouse drag or left and right keys for overhead camera rotation.")
)
rotationControl:addItem(textOrFallback("UI_OldPoint_CameraControlMouse", "Mouse control"), true)
rotationControl:addItem(textOrFallback("UI_OldPoint_CameraControlKeys", "Key control"))
local rotationKey = options:addKeyBind(
    "cameraRotationKey", textOrFallback("UI_OldPoint_RotationKey", "Camera rotation key"), Mouse.MMB,
    textOrFallback("UI_OldPoint_RotationKeyHelp", "Hold and move the mouse to rotate overhead view. Default: middle mouse button. Click to bind a mouse button or keyboard key; clear to disable. Unavailable with the fixed vanilla angle.")
)
local stepAngle = options:addComboBox("stepRotationAngle", textOrFallback("UI_OldPoint_StepAngle", "Rotation angle per step"),
    getText("UI_OldPoint_StepAngleHelp"))
stepAngle:addItem(textOrFallback("UI_OldPoint_ContinuousRotation", "Smooth rotation"), true)
stepAngle:addItem("45")
stepAngle:addItem("90")
stepAngle:addItem("180")
local stepLeft = options:addKeyBind("stepRotationLeft", textOrFallback("UI_OldPoint_StepLeft", "Rotate camera left"), 0,
    getText("UI_OldPoint_StepLeftHelp"))
local stepRight = options:addKeyBind("stepRotationRight", textOrFallback("UI_OldPoint_StepRight", "Rotate camera right"), 0,
    getText("UI_OldPoint_StepRightHelp"))
local viewCycle = options:addTickBox(
    "threeViewCycle",
    textOrFallback("UI_OldPoint_ThreeViewCycle", "Add isometric view to Shift+O cycle (keep shaders)"),
    true,
    getText("UI_OldPoint_ThreeViewCycleHelp")
)

local startupOverhead = options:addTickBox("startupOverhead", getText("UI_OldPoint_StartupOverhead"), false,
    getText("UI_OldPoint_StartupOverheadHelp"))

local nativeFixedView = options:addTickBox(
    "nativeFixedView",
    textOrFallback("UI_OldPoint_NativeFixedView", "Use vanilla fixed camera angle"),
    false,
    getText("UI_OldPoint_NativeFixedViewHelp")
)

local verticalViewAdjustment = options:addSlider("verticalViewAdjustment", getText("UI_OldPoint_VerticalViewAdjustment"),
    -30, 30, 1, 0, getText("UI_OldPoint_VerticalViewAdjustmentHelp"))

local minimumDistance = options:addSlider(
    "minimumDistance", textOrFallback("UI_OldPoint_MinimumDistance", "Minimum view distance"),
    10, 600, 1, 88,
    textOrFallback("UI_OldPoint_DistanceHelp", "100 = reference distance; the closest view makes the character larger; maximum 600")
)
local maximumDistance = options:addSlider(
    "maximumDistance", textOrFallback("UI_OldPoint_MaximumDistance", "Maximum view distance"),
    10, 600, 1, 600,
    textOrFallback("UI_OldPoint_DistanceHelp", "100 = reference distance; the closest view makes the character larger; maximum 600")
)

local steppedZoom = options:addTickBox("steppedZoom", getText("UI_OldPoint_SteppedZoom"), false,
    getText("UI_OldPoint_SteppedZoomHelp"))
local zoomStepSize = options:addSlider("zoomStepSize", getText("UI_OldPoint_ZoomStepSize"), 10, 600, 1, 50,
    getText("UI_OldPoint_ZoomStepSizeHelp"))

local function cameraModeOption(id, labelKey, fallback, helpKey, helpFallback)
    local option = options:addComboBox(id, textOrFallback(labelKey, fallback),
        textOrFallback(helpKey or "UI_OldPoint_AutomaticCameraHelp", helpFallback or "Experimental. Triggered only on a transition; manual camera changes remain available. Disabled by default."))
    option:addItem(textOrFallback("UI_OldPoint_CameraUnchanged", "Do not switch"), true)
    option:addItem(textOrFallback("UI_OldPoint_CameraFirstPerson", "First person"))
    option:addItem(textOrFallback("UI_OldPoint_CameraThirdPerson", "Third person"))
    option:addItem(textOrFallback("UI_OldPoint_CameraOverhead", "Overhead"))
    option:addItem(textOrFallback("UI_OldPoint_CameraVanilla", "Vanilla"))
    return option
end
local enteringBuilding = cameraModeOption("enteringBuildingMode", "UI_OldPoint_EnteringBuildingMode", "Camera when entering a building (Experimental)")
local leavingBuilding = cameraModeOption("leavingBuildingMode", "UI_OldPoint_LeavingBuildingMode", "Camera when leaving a building (Experimental)")
local enteringDriver = cameraModeOption("enteringDriverMode", "UI_OldPoint_EnteringDriverMode", "Camera when entering the driver's seat (Experimental)")
local leavingDriver = cameraModeOption("leavingDriverMode", "UI_OldPoint_LeavingDriverMode", "Camera when leaving the driver's seat (Experimental)")
local aimingCamera = cameraModeOption("aimingCameraMode", "UI_OldPoint_AimingCameraMode", "Camera when aiming (Experimental)",
    "UI_OldPoint_AimCameraHelp", "Default: do not switch. Switch once when aiming starts; preserve aim direction and aiming state.")
local releasedCamera = cameraModeOption("releasedCameraMode", "UI_OldPoint_ReleasedCameraMode", "Camera when releasing aim (Experimental)",
    "UI_OldPoint_ReleasedCameraHelp", "Default: do not switch. Switch once when aiming ends; preserve character facing direction.")

local tiltEnabled = options:addTickBox("tiltEnabled", getText("UI_OldPoint_TiltTilt"), false,
    getText("UI_OldPoint_TiltTiltHelp"))
local tiltFocus = options:addSlider("tiltFocus", getText("UI_OldPoint_TiltFocus"), 0, 100, 1, 50,
    getText("UI_OldPoint_TiltFocusHelp"))
local tiltBand = options:addSlider("tiltBand", getText("UI_OldPoint_TiltBand"), 0, 100, 1, 50,
    getText("UI_OldPoint_TiltBandHelp"))
local tiltBlurRadius = 75
local tiltCurve = options:addComboBox("tiltCurve", getText("UI_OldPoint_TiltCurve"),
    getText("UI_OldPoint_TiltCurveHelp"))
local tiltFollow = options:addTickBox("tiltFollow", getText("UI_OldPoint_TiltFollow"), false,
    getText("UI_OldPoint_TiltFollowHelp"))
tiltCurve:addItem(getText("UI_OldPoint_TiltSmooth"), true)
tiltCurve:addItem(getText("UI_OldPoint_TiltLinear"))

local visionRange = options:addTickBox(
    "visionRangeEnabled", textOrFallback("UI_OldPoint_VisionRange", "Enable vanilla field of view"), true,
    getText("UI_OldPoint_VisionRangeHelp")
)
local visionIndicator = options:addComboBox(
    "visionRangeIndicator", textOrFallback("UI_OldPoint_VisionIndicator", "Field of view indicator"),
    textOrFallback("UI_OldPoint_VisionHelp", "Overhead only. Use vanilla visibility for zombies. The arc shows the viewing angle, follows zoom and has a soft outward glow; no darkness mask.")
)
visionIndicator:addItem(textOrFallback("UI_OldPoint_VisionSimple", "Simple indicator"))
visionIndicator:addItem(textOrFallback("UI_OldPoint_VisionAiming", "Simple indicator (only while aiming)"), true)
visionIndicator:addItem(textOrFallback("UI_OldPoint_VisionNone", "None"))
local visionShade = options:addComboBox(
    "visionOutsideStyle", textOrFallback("UI_OldPoint_VisionShade", "Outside field of view"),
    textOrFallback("UI_OldPoint_VisionShadeHelp", "Overhead only. How to show everything your character can't see: outside its viewing angle or behind walls.")
)
visionShade:addItem(textOrFallback("UI_OldPoint_VisionShadeNone", "Unchanged"))
visionShade:addItem(textOrFallback("UI_OldPoint_VisionShadeDarken", "Darken (like vanilla)"), true)
visionShade:addItem(textOrFallback("UI_OldPoint_VisionShadeGrade", "Desaturate and tint"))
local visionShadeStrength = options:addSlider(
    "visionOutsideStrength", textOrFallback("UI_OldPoint_VisionShadeStrength", "Outside field of view strength"),
    0, 100, 5, 70,
    textOrFallback("UI_OldPoint_VisionShadeStrengthHelp", "How strongly the area outside your viewing angle is darkened or tinted.")
)
local playerOutline = options:addTickBox(
    "playerOcclusionOutline",
    textOrFallback("UI_OldPoint_PlayerOutline", "White outline on occluded parts of the player"),
    false,
    getText("UI_OldPoint_PlayerOutlineHelp")
)

local hiddenWallOpacity = options:addSlider(
    "hiddenWallOpacity", getText("UI_OldPoint_HiddenWallOpacity"), 0, 50, 1, 20,
    getText("UI_OldPoint_HiddenWallOpacityHelp")
)

local treeClearing = options:addTickBox(
    "treeClearing", textOrFallback("UI_OldPoint_TreeClearing", "Fade nearby trees"), true,
    getText("UI_OldPoint_TreeFadeHelp")
)
local treeClearingRadius = options:addSlider(
    "treeClearingRadiusExpanded", textOrFallback("UI_OldPoint_TreeClearingRadius", "Tree fade radius (tiles)"),
    0, 36, 1, 10,
    textOrFallback("UI_OldPoint_TreeClearingHelp", "On foot, the circle is centred on your character. Aiming extends the effect around your target. Driving extends it in the direction of travel. Set the radius to 0 to turn it off.")
)
local treeTransparency = options:addSlider(
    "treeTransparency", getText("UI_OldPoint_TreeTransparency"), 10, 100, 1, 100,
    getText("UI_OldPoint_TreeTransparencyHelp")
)

local hideUnenteredRooms = options:addTickBox("hideUnenteredRooms", getText("UI_OldPoint_HideUnenteredRooms"), false,
    getText("UI_OldPoint_HideUnenteredRoomsHelp"))

local stairView = options:addTickBox(
    "stairView", textOrFallback("UI_OldPoint_StairView", "See the upper floor while climbing stairs"), true,
    textOrFallback("UI_OldPoint_StairViewHelp", "On the upper half of a staircase, show the floor at its top with its lighting and the zombies near the landing, as Peek a View does.")
)

local aimingSystem = options:addComboBox("aimingSystem", textOrFallback("UI_OldPoint_AimingSystem", "Aiming system"),
    textOrFallback("UI_OldPoint_AimingSystemHelp", "Changes the crosshair when aiming guns in overhead view. Shots land inside the spread it shows instead of using the vanilla hit chance."))
aimingSystem:addItem(textOrFallback("UI_OldPoint_AimingVanilla", "Vanilla"), true)
aimingSystem:addItem(textOrFallback("UI_OldPoint_AimingImproved", "Improved"))

local itemMenu = options:addTickBox("viewpointItemMenu", getText("UI_OldPoint_ItemMenu"), false,
    getText("UI_OldPoint_ItemMenuHelp"))

local memoryPolicy = options:addComboBox("memoryPolicy", textOrFallback("UI_OldPoint_MemoryPolicy", "Memory policy"),
    textOrFallback("UI_OldPoint_MemoryHelp", "Automatic adjusts Viewpoint cache ceilings for physical RAM. Memory saving uses smaller caches and floor detail. Native keeps Viewpoint budgets. Restart after changing for full effect."))
memoryPolicy:addItem(textOrFallback("UI_OldPoint_MemoryAuto", "Automatic (physical RAM)"))
memoryPolicy:addItem(textOrFallback("UI_OldPoint_MemorySaving", "Memory saving"))
memoryPolicy:addItem(textOrFallback("UI_OldPoint_MemoryNative", "Viewpoint settings"), true)

-- Controller options stay below everything else, and debug options come last.
local cameraButton = options:addComboBox("controllerCameraButton", getText("UI_OldPoint_PadCameraButton"),
    getText("UI_OldPoint_PadCameraButtonHelp"))
cameraButton:addItem("L3")
cameraButton:addItem("LB", true)
-- New IDs reset the old percentage-based values once; both menus share these multipliers.
local padGain = options:addSlider("gamepadAimSpeed", getText("UI_OldPoint_PadGain"), 0.2, 4, 0.1, 1,
    getText("UI_OldPoint_PadGainHelp"))
local lockGain = options:addSlider("gamepadLockSpeed", getText("UI_OldPoint_LockGain"), 0.2, 4, 0.1, 1,
    getText("UI_OldPoint_LockGainHelp"))
local padAssist = options:addTickBox("gamepadAimAssist", getText("UI_OldPoint_PadAssist"), false,
    getText("UI_OldPoint_PadAssistHelp"))
local padHead = options:addTickBox("gamepadAssistHead", getText("UI_OldPoint_PadHead"), false,
    getText("UI_OldPoint_PadHeadHelp"))

local padLock = options:addTickBox("gamepadTargetLock", getText("UI_OldPoint_PadLock"), false,
    getText("UI_OldPoint_PadLockHelp"))
local backpack = options:addTickBox("controllerBackpack", getText("UI_OldPoint_ControllerBackpack"), false,
    getText("UI_OldPoint_ControllerBackpackHelp"))

local scenePick = options:addTickBox("scenePick", getText("UI_OldPoint_ScenePick"), false,
    getText("UI_OldPoint_ScenePickHelp"))
local shotLog = options:addTickBox("shotLog", getText("UI_OldPoint_ShotLog"), false,
    getText("UI_OldPoint_ShotLogHelp"))
local unlimitedAmmo = options:addTickBox("unlimitedAmmo", getText("UI_OldPoint_UnlimitedAmmo"), false,
    getText("UI_OldPoint_UnlimitedAmmoHelp"))
local debugMenu = options:addTickBox("showDebugMenu", getText("UI_OldPoint_ShowDebugMenu"), false,
    getText("UI_OldPoint_ShowDebugMenuHelp"))

local mirrorOptions = {
    cameraButton,
    tiltEnabled, tiltFocus, tiltBand, tiltCurve, tiltFollow,
    debugMenu, scenePick, shotLog, unlimitedAmmo,
    itemMenu, backpack,
    enterOverheadKey, resetOverheadKey, rotationControl, rotationKey, stepAngle,
    stepLeft, stepRight, viewCycle, startupOverhead, nativeFixedView, verticalViewAdjustment, enteringBuilding, leavingBuilding,
    enteringDriver, leavingDriver, aimingCamera, releasedCamera, playerOutline,
    aimingSystem, visionRange, visionIndicator, visionShade, visionShadeStrength, minimumDistance, maximumDistance,
    steppedZoom, zoomStepSize, padGain, padAssist, padHead, padLock, lockGain,
    memoryPolicy, hiddenWallOpacity, treeClearing, treeClearingRadius, treeTransparency, stairView, hideUnenteredRooms
}
local mirrorReady = false
local mirrorFailed = false

local function mirrorAvailable()
    if mirrorFailed then return false end
    if OldPointBridge.settingsAvailable and not OldPointBridge.settingsAvailable() then
        mirrorFailed = true
        mirrorReady = false
        return false
    end
    return true
end

local function tryMirror(action)
    if mirrorFailed then return false end
    local ok, result = pcall(action)
    if not ok then
        mirrorFailed = true
        mirrorReady = false
        print("[OldPoint] Viewpoint menu sync disabled. Use ModOptions. " .. tostring(result))
        return false
    end
    return result
end
local minimumMigrationDone = false
local menuLayout = {
    {"SettingsCamera",
        {"GroupOptions", startupOverhead, viewCycle, nativeFixedView},
        {"GroupKeys", enterOverheadKey, resetOverheadKey, rotationControl, rotationKey, stepAngle, stepLeft, stepRight},
        {"GroupView", verticalViewAdjustment, minimumDistance, maximumDistance, steppedZoom, zoomStepSize},
        {"GroupAuto", enteringBuilding, leavingBuilding, enteringDriver, leavingDriver, aimingCamera, releasedCamera},
        {"GroupTilt", tiltEnabled, tiltFocus, tiltBand, tiltCurve, tiltFollow}},
    {"SettingsVisual",
        {"GroupVision", visionRange, visionIndicator, visionShade, visionShadeStrength},
        {"GroupCutaway", playerOutline, hiddenWallOpacity, treeClearing, treeClearingRadius, treeTransparency, stairView, hideUnenteredRooms}},
    {"GroupFeatures",
        {"GroupAimSystem", aimingSystem},
        {"GroupLoot", itemMenu}},
    {"SettingsPerformance",
        {"SettingsPerformance", memoryPolicy}},
    {"SettingsExperimental"},
    {"PadTab",
        {"SettingsAiming", padGain, padAssist, padHead, padLock, lockGain},
        {"GroupLoot", itemMenu, backpack},
        {"GroupPadCamera", cameraButton}},
    {"GroupDebug",
        {"GroupDebug", debugMenu, scenePick, shotLog, unlimitedAmmo}},
}

local function registerMirror()
    if mirrorReady or not OldPointBridge or not OldPointBridge.settingsToggle then return end
    if not mirrorAvailable() then return end
    local descriptions, sections = {}, {}
    for _, tab in ipairs(menuLayout) do
        local rows = {getText("UI_OldPoint_" .. tab[1])}
        for i = 2, #tab do
            local group = tab[i]
            local fields = {getText("UI_OldPoint_" .. group[1])}
            for j = 2, #group do
                local id = group[j].id
                fields[#fields + 1] = id
                sections[id] = sections[id] or ("OldPoint/" .. rows[1])
            end
            rows[#rows + 1] = table.concat(fields, "\t")
        end
        descriptions[#descriptions + 1] = table.concat(rows, "\n")
    end
    OldPointBridge.settingsTabs(table.concat(descriptions, "\r"))
    if not mirrorAvailable() then return end
    for _, option in ipairs(mirrorOptions) do
        local section = sections[option.id]
        local help = option.tooltip or ""
        if option.type == "tickbox" then
            OldPointBridge.settingsToggle(option.id, option.name, section, help, option:getValue() == true)
        elseif option.type == "slider" then
            -- Register the neutral reset point; applyOptions then syncs the player's saved angle.
            local initial = option == hiddenWallOpacity and 20 or option == verticalViewAdjustment and 0
                or (option == padGain or option == lockGain) and 1
                or (tonumber(option:getValue()) or option.value)
            OldPointBridge.settingsNumber(option.id, option.name, section, help,
                option.min, option.max, option.step, initial)
        elseif option.type == "combobox" then
            local values = {}
            for i = 1, #option.values do values[i] = tostring(i - 1) end
            OldPointBridge.settingsChoice(option.id, option.name, section, help,
                table.concat(values, "\t"), table.concat(option.values, "\t"),
                (tonumber(option:getValue()) or 1) - 1)
        elseif option.type == "keybind" then
            OldPointBridge.settingsKey(option.id, option.name, section, help, tonumber(option:getValue()) or 0)
        end
        if not mirrorAvailable() then return end
    end
    if OldPointBridge.settingsShownWhen then
        for _, option in ipairs({tiltFocus, tiltBand, tiltCurve, tiltFollow}) do
            OldPointBridge.settingsShownWhen(option.id, "tiltEnabled", 1)
        end
        for _, option in ipairs({visionIndicator, visionShade, visionShadeStrength}) do
            OldPointBridge.settingsShownWhen(option.id, visionRange.id, 1)
        end
        OldPointBridge.settingsShownWhen(treeClearingRadius.id, treeClearing.id, 1)
        OldPointBridge.settingsShownWhen(treeTransparency.id, treeClearing.id, 1)
        OldPointBridge.settingsShownWhen(padHead.id, padAssist.id, 1)
        OldPointBridge.settingsShownWhen(lockGain.id, padLock.id, 1)
        OldPointBridge.settingsShownWhen("controllerBackpack", "viewpointItemMenu", 1)
        OldPointBridge.settingsShownWhen("zoomStepSize", "steppedZoom", 1)
        OldPointBridge.settingsShownWhen("verticalViewAdjustment", "nativeFixedView", 0)
        OldPointBridge.settingsShownWhen("cameraRotationKey", "cameraControlMode", 0)
        for _, id in ipairs({"stepRotationAngle", "stepRotationLeft", "stepRotationRight"}) do
            OldPointBridge.settingsShownWhen(id, "cameraControlMode", 1)
        end
    end
    mirrorReady = mirrorAvailable()
end

local function pushMirror()
    if not mirrorReady then return end
    for _, option in ipairs(mirrorOptions) do
        local value = option:getValue()
        if option.type == "tickbox" then value = value == true and 1 or 0
        elseif option.type == "combobox" then value = (tonumber(value) or 1) - 1 end
        OldPointBridge.settingsPut(option.id, tonumber(value) or 0)
        if not mirrorAvailable() then return end
    end
end

local function pollMirror()
    local changed = OldPointBridge.settingsChanged()
    if not mirrorAvailable() or not changed then return false end
    -- Read everything before committing any changes to ModOptions.
    local values = {}
    for i, option in ipairs(mirrorOptions) do
        values[i] = OldPointBridge.settingsGet(option.id)
        if not mirrorAvailable() then return false end
    end
    for i, option in ipairs(mirrorOptions) do
        local value = values[i]
        if value and value == value then
            if option.type == "tickbox" then option:setValue(value ~= 0)
            elseif option.type == "combobox" then option:setValue(math.floor(value) + 1)
            elseif option.type == "slider" then
                local step = option.step or 1
                local snapped = option.min + math.floor((value - option.min) / step + 0.5) * step
                option:setValue(math.max(option.min, math.min(option.max, snapped)))
            else option:setValue(math.floor(value + 0.5)) end
        end
    end
    return true
end

local function applyOptions()
    OldPointPadCameraLB = cameraButton:getValue() ~= 1
    if OldPointBridge and OldPointBridge.setControllerCameraLB then OldPointBridge.setControllerCameraLB(OldPointPadCameraLB) end
    if OldPointBridge and OldPointBridge.setVerticalViewAdjustment then
        OldPointBridge.setVerticalViewAdjustment(verticalViewAdjustment:getValue())
    end
    if OldPointBridge and OldPointBridge.configureTiltShift then
        OldPointBridge.configureTiltShift(tiltEnabled:getValue(), tiltFocus:getValue(), tiltBand:getValue(),
            tiltBlurRadius, tiltBlurRadius, tiltCurve:getValue() - 1, tiltFollow:getValue())
    end
    if OldPointBridge and OldPointBridge.setLockSensitivity then
        OldPointBridge.setLockSensitivity(lockGain:getValue())
    end
    if OldPointBridge and OldPointBridge.setAssistHead then
        OldPointBridge.setAssistHead(padHead:getValue() == true)
    end
    if OldPointBridge and OldPointBridge.setGamepadTargetLock then
        OldPointBridge.setGamepadTargetLock(padLock:getValue() == true)
    end
    if OldPointBridge and OldPointBridge.configureGamepadAim then
        OldPointBridge.configureGamepadAim(padGain:getValue(), padAssist:getValue() == true)
    end
    OldPointShotLogEnabled = shotLog:getValue() == true
    if OldPointSetUnlimitedAmmo then OldPointSetUnlimitedAmmo(unlimitedAmmo:getValue() == true) end
    if OldPointBridge and OldPointBridge.configureShotLog then
        OldPointBridge.configureShotLog(OldPointShotLogEnabled)
    end
    OldPointDebugMenuEnabled = debugMenu:getValue() == true
    if OldPointBridge and OldPointBridge.setControllerBackpack then
        OldPointBridge.setControllerBackpack(backpack:getValue() == true)
    end
    if OldPointBridge and OldPointBridge.setItemMenuEnabled then
        OldPointBridge.setItemMenuEnabled(itemMenu:getValue() == true)
    end
    if OldPointBridge and OldPointBridge.setMemoryPolicy then
        OldPointBridge.setMemoryPolicy((tonumber(memoryPolicy:getValue()) or 3) - 1)
    end
    if OldPointBridge and OldPointBridge.setAimingSystem then
        OldPointBridge.setAimingSystem((tonumber(aimingSystem:getValue()) or 1) - 1)
    end
    if OldPointBridge and OldPointBridge.configureStepRotation then
        local degrees = ({0, 45, 90, 180})[tonumber(stepAngle:getValue()) or 1] or 0
        OldPointBridge.configureStepRotation(rotationControl:getValue() == 2, degrees,
            true, tonumber(stepLeft:getValue()) or 0, tonumber(stepRight:getValue()) or 0)
    end
    if OldPointBridge and OldPointBridge.setRotationKey then
        OldPointBridge.setRotationKey(tonumber(rotationKey:getValue()) or Mouse.MMB)
    end
    if OldPointBridge and OldPointBridge.setVisionRange then
        OldPointBridge.setVisionRange(visionRange:getValue() == true,
            (tonumber(visionIndicator:getValue()) or 2) - 1)
    end
    if OldPointBridge and OldPointBridge.setVisionShade then
        OldPointBridge.setVisionShade((tonumber(visionShade:getValue()) or 2) - 1,
            tonumber(visionShadeStrength:getValue()) or 70)
    end
    if OldPointBridge and OldPointBridge.setAutomaticCameraModes then
        OldPointBridge.setAutomaticCameraModes(
            (tonumber(enteringBuilding:getValue()) or 1) - 1,
            (tonumber(leavingBuilding:getValue()) or 1) - 1,
            (tonumber(enteringDriver:getValue()) or 1) - 1,
            (tonumber(leavingDriver:getValue()) or 1) - 1)
    end
    if OldPointBridge and OldPointBridge.setAimCameraModes then
        OldPointBridge.setAimCameraModes(
            (tonumber(aimingCamera:getValue()) or 1) - 1,
            (tonumber(releasedCamera:getValue()) or 1) - 1)
    end
    local minimum = math.max(10, math.min(600, tonumber(minimumDistance:getValue()) or 88))
    local migratedMinimum = false
    if not minimumMigrationDone and getSpecificPlayer(0)
        and OldPointBridge and OldPointBridge.nativeMinimumDistance then
        minimumMigrationDone = true
        local closest = math.ceil(OldPointBridge.nativeMinimumDistance())
        -- Earlier versions saved a forced minimum into this slider.
        if math.abs(minimum - closest) <= 1
            or math.abs(minimum - math.ceil(closest / 0.55)) <= 2
            or math.abs(minimum - math.ceil(closest * 0.70 / 0.55)) <= 2 then
            minimum = 88
            migratedMinimum = true
        end
    end
    local maximum = math.max(minimum, math.min(600, tonumber(maximumDistance:getValue()) or 600))
    minimumDistance:setValue(minimum)
    maximumDistance:setValue(maximum)
    if OldPointBridge and OldPointBridge.setEnabled then
        OldPointBridge.setEnabled(viewCycle:getValue() == true)
    end
    if OldPointBridge and OldPointBridge.configureZoom then
        OldPointBridge.configureZoom(minimum, maximum, steppedZoom:getValue() == true, zoomStepSize:getValue())
    elseif OldPointBridge and OldPointBridge.setZoomLimits then
        OldPointBridge.setZoomLimits(minimum, maximum)
    end
    if OldPointBridge and OldPointBridge.setNativeFixedView then
        OldPointBridge.setNativeFixedView(nativeFixedView:getValue() == true)
    end
    if OldPointBridge and OldPointBridge.setPlayerOutline then
        OldPointBridge.setPlayerOutline(playerOutline:getValue() == true)
    end
    if OldPointBridge and OldPointBridge.setTreeClearing then
        local radius = math.max(0, math.min(36, tonumber(treeClearingRadius:getValue()) or 10))
        treeClearingRadius:setValue(radius)
        OldPointBridge.setTreeClearing(treeClearing:getValue() == true and radius > 0, radius)
    end
    if OldPointBridge and OldPointBridge.setTreeTransparency then
        local transparency = math.max(10, math.min(100, tonumber(treeTransparency:getValue()) or 100))
        treeTransparency:setValue(transparency)
        OldPointBridge.setTreeTransparency(transparency)
    end
    if OldPointBridge and OldPointBridge.setHiddenWallOpacity then
        local opacity = math.max(0, math.min(50, tonumber(hiddenWallOpacity:getValue()) or 20))
        hiddenWallOpacity:setValue(opacity)
        OldPointBridge.setHiddenWallOpacity(opacity)
    end
    if OldPointBridge and OldPointBridge.setHideUnenteredRooms then
        OldPointBridge.setHideUnenteredRooms(hideUnenteredRooms:getValue() == true)
    end
    if OldPointBridge and OldPointBridge.setStairView then
        OldPointBridge.setStairView(stairView:getValue() == true)
    end
    if mirrorReady then tryMirror(pushMirror) end
    if migratedMinimum then PZAPI.ModOptions:save() end
end

options.apply = applyOptions
local function enterStartupView()
    if not getPlayer() or isGamePaused() then return end
    Events.OnTick.Remove(enterStartupView)
    if startupOverhead:getValue() and OldPointBridge and not OldPointBridge.topDownActive() then
        OldPointBridge.enterOverheadRemembered()
    end
end
Events.OnGameStart.Add(applyOptions)
Events.OnGameStart.Add(function()
    if OldPointBridge and OldPointBridge.resetAutomaticCamera then OldPointBridge.resetAutomaticCamera() end
    if OldPointBridge and OldPointBridge.resetAimCamera then OldPointBridge.resetAimCamera() end
    if startupOverhead:getValue() then Events.OnTick.Add(enterStartupView) end
end)
Events.OnTick.Add(function()
    if mirrorReady and tryMirror(pollMirror) then
        applyOptions()
        PZAPI.ModOptions:save()
    end
    if OldPointBridge and OldPointBridge.updateImprovedAim then OldPointBridge.updateImprovedAim() end
    if OldPointBridge and OldPointBridge.updateAutomaticCamera then OldPointBridge.updateAutomaticCamera() end
    if OldPointBridge and OldPointBridge.updateAimCamera then OldPointBridge.updateAimCamera() end
    if OldPointBridge and OldPointBridge.updateStepRotation then
        local allowed = not (MainOptions and MainOptions.instance and MainOptions.instance:isVisible())
        OldPointBridge.updateStepRotation(allowed)
    end
end)

Events.OnPostUIDraw.Add(function()
    if OldPointBridge and OldPointBridge.updateScenePick then
        OldPointBridge.updateScenePick(scenePick:getValue() == true)
    elseif scenePick:getValue() == true and OldPointBridge and OldPointBridge.drawScenePick then
        OldPointBridge.drawScenePick()
    end
    if OldPointBridge and OldPointBridge.drawVehicleArea then OldPointBridge.drawVehicleArea() end
    if OldPointBridge and OldPointBridge.drawImprovedAim then OldPointBridge.drawImprovedAim() end
end)
Events.OnHitZombie.Add(function(zombie, attacker, bodyPart, weapon)
    if OldPointBridge and OldPointBridge.improvedAimHit then OldPointBridge.improvedAimHit(zombie, attacker, bodyPart, weapon) end
end)

-- The game's own options page has two gaps: no help on drop-down lists, and no way to hide rows that do not
-- apply. Rows only move inside OldPoint's section, so other mods on the page keep their place.
local pageRows
local function rowControl(option)
    local element = option.element
    if not element then return nil end
    -- Key bindings keep a plain table with the button in it. Sliders sit in their own small panel.
    if element.btn then return element.btn end
    return option.type == "slider" and element.parent or element
end

local function collectRows(panel)
    local rows, last = {}, nil
    for _, option in ipairs(options.data) do
        local control = rowControl(option)
        if control then
            last = {id = option.id, y = control:getY(), kids = {}}
            rows[#rows + 1] = last
        end
    end
    for i, row in ipairs(rows) do row.height = rows[i + 1] and rows[i + 1].y - row.y or 0 end
    for _, child in pairs(panel:getChildren()) do
        for _, row in ipairs(rows) do
            if math.abs(child:getY() - row.y) < 1 then
                row.kids[#row.kids + 1] = child
                break
            end
        end
    end
    pageRows = #rows > 0 and {panel = panel, rows = rows} or nil
end

local function updateRows()
    if not pageRows or not pageRows.panel:isVisible() then return end
    local keyMode = rotationControl.element.selected == 2
    local showStep = steppedZoom.element:isSelected(1) == true
    if pageRows.keyMode == keyMode and pageRows.showStep == showStep then return end
    pageRows.keyMode, pageRows.showStep = keyMode, showStep
    local shown = {
        [rotationKey.id] = not keyMode, [stepAngle.id] = keyMode,
        [stepLeft.id] = keyMode, [stepRight.id] = keyMode, [zoomStepSize.id] = showStep
    }
    local shift = 0
    for _, row in ipairs(pageRows.rows) do
        local visible = shown[row.id] ~= false
        for _, child in ipairs(row.kids) do
            child:setVisible(visible)
            -- Move by the difference: another mod may have moved the whole section since.
            child:setY(child:getY() + shift - (row.shift or 0))
        end
        row.shift = shift
        if not visible then shift = shift - row.height end
    end
end
Events.OnPreUIDraw.Add(updateRows)

if MainOptions and MainOptions.addModOptionsPanel then
    local addPanel = MainOptions.addModOptionsPanel
    function MainOptions:addModOptionsPanel(...)
        local result = addPanel(self, ...)
        for _, option in ipairs(mirrorOptions) do
            if option.type == "combobox" and option.tooltip and option.element then
                option.element:setToolTipMap({defaultTooltip = getText(option.tooltip)})
            end
        end
        collectRows(self.mainPanel)
        return result
    end
end

local function migrateRotationOptions()
    local oldMode
    local oldOptions = PZAPI.ModOptions.OtherOptions or {}
    for i = #oldOptions, 1, -1 do
        local line = oldOptions[i]
        local value = line:match("^tickbox|OldPoint|stepRotation|([^|\r\n]+)")
        if value then oldMode = value == "true"; table.remove(oldOptions, i) end
        if line:match("^tickbox|OldPoint|stepRotationSmooth|") then table.remove(oldOptions, i) end
    end
    if oldMode ~= nil then
        rotationControl:setValue(oldMode and 2 or 1)
        stepAngle:setValue(oldMode and math.min(4, (tonumber(stepAngle:getValue()) or 2) + 1) or 1)
        PZAPI.ModOptions:save()
    end
end

Events.OnGameBoot.Add(function()
    pcall(function() PZAPI.ModOptions:load() end)
    migrateRotationOptions()
    tryMirror(registerMirror)
    applyOptions()
end)

Events.OnKeyPressed.Add(function(key)
    if not getPlayer() or not OldPointBridge then return end
    local enterKey = tonumber(enterOverheadKey:getValue()) or 0
    local resetKey = tonumber(resetOverheadKey:getValue()) or 0
    if resetKey > 0 and key == resetKey and OldPointBridge.resetOverheadOrientation then
        OldPointBridge.resetOverheadOrientation()
    elseif enterKey > 0 and key == enterKey and OldPointBridge.enterOverheadRemembered then
        OldPointBridge.enterOverheadRemembered()
    end
end)
return options

package eu.mikart.wheelboat;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;

import java.nio.FloatBuffer;
import java.util.Locale;

public final class WheelController {
    private static final int DEVICE_SCAN_INTERVAL_TICKS = 20;
    private static final WheelController INSTANCE = new WheelController();

    private final WheelboatConfig config = WheelboatConfig.current();
    private final ForceFeedbackManager forceFeedback = new ForceFeedbackManager();
    private final WheelJoysticks joysticks = WheelJoysticks.create();
    private WheelJoysticks.Device selectedJoystick;
    private int scanCooldown;
    private long nextAxisLog;
    private float capturedSteeringCenter;
    private boolean hasCapturedSteeringCenter;
    private float steering;
    private float accelerator;
    private float brake;
    private float steeringScale = 1.0F;
    private float acceleratorScale = 1.0F;
    private float brakeScale = 1.0F;
    private boolean active;

    public static Input enrichInput(Input keyboardInput) {
        return INSTANCE.applyWheelInput(keyboardInput);
    }

    public static float steeringAmount() {
        return INSTANCE.active ? INSTANCE.steeringScale : 1.0F;
    }

    public static float acceleratorAmount() {
        return INSTANCE.active ? INSTANCE.acceleratorScale : 1.0F;
    }

    public static float brakeAmount() {
        return INSTANCE.active ? INSTANCE.brakeScale : 1.0F;
    }

    static void configChanged() {
        INSTANCE.resetConfiguredDevice();
    }

    private Input applyWheelInput(Input keyboardInput) {
        Minecraft client = Minecraft.getInstance();

        if (!isDrivingBoat(client) || !config.enabled) {
            deactivate();
            return keyboardInput;
        }

        FloatBuffer axes = getAxes();
        if (axes == null) {
            deactivate();
            return keyboardInput;
        }

        updateAnalogValues(axes);
        active = true;
        steeringScale = !config.analogInput || keyboardInput.left() || keyboardInput.right() ? 1.0F : Math.abs(steering);
        acceleratorScale = !config.analogInput || keyboardInput.forward() ? 1.0F : accelerator;
        brakeScale = !config.analogInput || keyboardInput.backward() ? 1.0F : brake;
        logAxesIfEnabled(axes);

        updateForceFeedback(client);

        boolean wheelLeft = steering < -config.steeringDeadzone;
        boolean wheelRight = steering > config.steeringDeadzone;
        boolean wheelForward = accelerator > config.acceleratorThreshold;
        boolean wheelBackward = brake > config.brakeThreshold;

        return new Input(keyboardInput.forward() || wheelForward, keyboardInput.backward() || wheelBackward, keyboardInput.left() || wheelLeft, keyboardInput.right() || wheelRight, keyboardInput.jump(), keyboardInput.shift(), keyboardInput.sprint());
    }

    private void updateAnalogValues(final FloatBuffer axes) {
        float rawSteering = readAxis(axes, config.steeringAxis);
        float center = config.autoCenterSteering && hasCapturedSteeringCenter ? capturedSteeringCenter : config.steeringCenter;
        steering = normalizeSteering(rawSteering, config.steeringMinimum, center, config.steeringMaximum);
        if (config.invertSteering) {
            steering = -steering;
        }

        if (config.combinedPedals) {
            float rawPedals = hasAxis(axes, config.acceleratorAxis) ? axes.get(config.acceleratorAxis) : config.combinedPedalsRestingValue;
            float pedals = normalizeSteering(rawPedals, config.combinedPedalsAcceleratorValue, config.combinedPedalsRestingValue, config.combinedPedalsBrakeValue);
            if (config.invertCombinedPedals) {
                pedals = -pedals;
            }
            accelerator = Math.max(0.0F, -pedals);
            brake = Math.max(0.0F, pedals);
        } else {
            accelerator = readPedal(axes, config.acceleratorAxis, config.acceleratorRestingValue, config.acceleratorPressedValue, config.invertAccelerator);
            brake = readPedal(axes, config.brakeAxis, config.brakeRestingValue, config.brakePressedValue, config.invertBrake);
        }
    }

    private void resetConfiguredDevice() {
        selectedJoystick = null;
        joysticks.close();
        scanCooldown = 0;
        hasCapturedSteeringCenter = false;
        forceFeedback.update(new ForceFeedbackRequest(false, config.forceFeedbackDevice, 0.0F, 0.0F));
    }

    private FloatBuffer getAxes() {
        if (selectedJoystick != null) {
            FloatBuffer axes = joysticks.axes(selectedJoystick);
            if (axes != null) {
                return axes;
            }
            resetConfiguredDevice();
        }

        if (scanCooldown-- > 0) {
            return null;
        }
        scanCooldown = DEVICE_SCAN_INTERVAL_TICKS;

        for (WheelJoysticks.Device device : joysticks.devices()) {
            if (!matchesConfiguredDevice(device)) {
                continue;
            }

            FloatBuffer axes = joysticks.axes(device);
            if (axes == null || !hasAxis(axes, config.steeringAxis)) {
                joysticks.close();
                continue;
            }

            selectedJoystick = device;
            capturedSteeringCenter = axes.get(config.steeringAxis);
            hasCapturedSteeringCenter = true;
            WheelboatClient.LOGGER.info("Using steering wheel device {}: {}, captured steering center {}", device.index(), device.name(), capturedSteeringCenter);
            return axes;
        }
        return null;
    }

    private boolean matchesConfiguredDevice(WheelJoysticks.Device device) {
        if (config.joystickId >= 0 && device.index() != config.joystickId) {
            return false;
        }
        if (!config.deviceNameContains.isBlank()) {
            return device.name() != null && device.name().toLowerCase(Locale.ROOT).contains(config.deviceNameContains.toLowerCase(Locale.ROOT));
        }
        return config.joystickId >= 0 || isLikelyWheel(device.name());
    }

    private static boolean isLikelyWheel(String name) {
        if (name == null) {
            return false;
        }

        String lowerName = name.toLowerCase(Locale.ROOT);
        return lowerName.contains("moza") || lowerName.contains("wheel") || lowerName.contains("racing") || lowerName.contains("steering") || lowerName.contains("driving force");
    }

    private void deactivate() {
        active = false;
        steering = 0.0F;
        accelerator = 0.0F;
        brake = 0.0F;
        steeringScale = 1.0F;
        acceleratorScale = 1.0F;
        brakeScale = 1.0F;
        forceFeedback.update(new ForceFeedbackRequest(false, config.forceFeedbackDevice, 0.0F, 0.0F));
    }

    private static boolean isDrivingBoat(Minecraft client) {
        return client.player != null && client.mouseHandler.isMouseGrabbed() && client.player.getVehicle() instanceof AbstractBoat boat && boat.getControllingPassenger() == client.player;
    }

    private void updateForceFeedback(Minecraft client) {
        if (!config.forceFeedback || !client.isWindowActive() || client.player == null || !(client.player.getVehicle() instanceof AbstractBoat boat)) {
            forceFeedback.update(new ForceFeedbackRequest(false, config.forceFeedbackDevice, 0.0F, 0.0F));
            return;
        }

        SurfaceMaterial material = SurfaceMaterial.under(boat);
        MaterialForceFeedback materialFeedback = config.forceFeedbackFor(material);
        float spring = config.forceFeedbackStrength * materialFeedback.springMultiplier;
        float roughness = config.forceFeedbackStrength * materialFeedback.roughness * Math.max(accelerator, brake);
        forceFeedback.update(new ForceFeedbackRequest(true, config.forceFeedbackDevice, spring, roughness));
    }

    private static float readAxis(FloatBuffer axes, int index) {
        return hasAxis(axes, index) ? axes.get(index) : 0.0F;
    }

    private static boolean hasAxis(FloatBuffer axes, int index) {
        return index >= 0 && index < axes.limit();
    }

    private static float normalizeSteering(float value, float minimum, float center, float maximum) {
        float range = value < center ? center - minimum : maximum - center;
        return range <= 0.0001F ? 0.0F : Math.clamp((value - center) / range, -1.0F, 1.0F);
    }

    private static float readPedal(FloatBuffer axes, int index, float resting, float pressed, boolean inverted) {
        float range = pressed - resting;
        if (!hasAxis(axes, index) || Math.abs(range) <= 0.0001F) {
            return 0.0F;
        }
        float amount = Math.clamp((axes.get(index) - resting) / range, 0.0F, 1.0F);
        return inverted ? 1.0F - amount : amount;
    }

    private void logAxesIfEnabled(FloatBuffer axes) {
        long now = System.currentTimeMillis();
        if (!config.logAxes || now < nextAxisLog) {
            return;
        }
        nextAxisLog = now + 1000L;

        StringBuilder values = new StringBuilder();
        for (int index = 0; index < axes.limit(); index++) {
            if (index > 0) {
                values.append(", ");
            }
            values.append(index).append('=').append(String.format(Locale.ROOT, "%.3f", axes.get(index)));
        }
        WheelboatClient.LOGGER.info("Steering wheel axes: {} | normalized steering={}, accelerator={}, brake={}", values, steering, accelerator, brake);
    }
}

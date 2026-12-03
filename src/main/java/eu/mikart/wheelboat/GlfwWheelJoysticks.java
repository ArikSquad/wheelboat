package eu.mikart.wheelboat;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeWin32;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

final class GlfwWheelJoysticks implements WheelJoysticks {
    @Override
    public List<Device> devices() {
        List<Device> devices = new ArrayList<>();
        for (int id = GLFW.GLFW_JOYSTICK_1; id <= GLFW.GLFW_JOYSTICK_LAST; id++) {
            if (GLFW.glfwJoystickPresent(id)) {
                devices.add(new Device(id, id, GLFW.glfwGetJoystickName(id)));
            }
        }
        return devices;
    }

    @Override
    public FloatBuffer axes(Device device) {
        return Objects.equals(device.name(), GLFW.glfwGetJoystickName(device.id()))
            ? GLFW.glfwGetJoystickAxes(device.id()) : null;
    }

    @Override
    public void close() {
    }

    static long win32WindowHandle(long window) {
        return GLFWNativeWin32.glfwGetWin32Window(window);
    }
}

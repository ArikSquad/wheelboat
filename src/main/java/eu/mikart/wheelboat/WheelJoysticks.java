package eu.mikart.wheelboat;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.nio.FloatBuffer;
import java.util.List;

interface WheelJoysticks {
    static boolean usesSdl() {
        return FabricLoader.getInstance().getModContainer("minecraft").orElseThrow()
            .getMetadata().getVersion().getFriendlyString().equals("26.3");
    }

    static WheelJoysticks create() {
        return usesSdl() ? new SdlWheelJoysticks() : new GlfwWheelJoysticks();
    }

    static long win32WindowHandle() {
        long window = Minecraft.getInstance().getWindow().handle();
        return usesSdl() ? SdlWheelJoysticks.win32WindowHandle(window) : GlfwWheelJoysticks.win32WindowHandle(window);
    }

    List<Device> devices();

    FloatBuffer axes(Device device);

    void close();

    record Device(int index, int id, String name) {}
}

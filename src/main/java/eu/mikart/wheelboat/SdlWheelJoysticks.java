package eu.mikart.wheelboat;

import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLInit;
import org.lwjgl.sdl.SDLJoystick;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLStdinc;
import org.lwjgl.sdl.SDLVideo;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

final class SdlWheelJoysticks implements WheelJoysticks {
    private boolean initialized;
    private boolean initializationFailureLogged;
    private long joystick;
    private FloatBuffer axes;

    @Override
    public List<Device> devices() {
        if (!initialized) {
            initialized = SDLInit.SDL_InitSubSystem(SDLInit.SDL_INIT_JOYSTICK);
            if (!initialized) {
                if (!initializationFailureLogged) {
                    WheelboatClient.LOGGER.warn("Could not initialize SDL joysticks: {}", SDLError.SDL_GetError());
                    initializationFailureLogged = true;
                }
                return List.of();
            }
        }

        IntBuffer ids = SDLJoystick.SDL_GetJoysticks();
        if (ids == null) {
            return List.of();
        }
        try {
            List<Device> devices = new ArrayList<>(ids.remaining());
            for (int index = 0; index < ids.limit(); index++) {
                int id = ids.get(index);
                devices.add(new Device(index, id, SDLJoystick.SDL_GetJoystickNameForID(id)));
            }
            return devices;
        } finally {
            SDLStdinc.SDL_free(ids);
        }
    }

    @Override
    public FloatBuffer axes(Device device) {
        if (joystick == 0L) {
            joystick = SDLJoystick.SDL_OpenJoystick(device.id());
            if (joystick == 0L) {
                return null;
            }
            int count = SDLJoystick.SDL_GetNumJoystickAxes(joystick);
            if (count <= 0) {
                close();
                return null;
            }
            axes = FloatBuffer.allocate(count);
        }

        if (!SDLJoystick.SDL_JoystickConnected(joystick)) {
            return null;
        }
        for (int index = 0; index < axes.limit(); index++) {
            short value = SDLJoystick.SDL_GetJoystickAxis(joystick, index);
            axes.put(index, value < 0 ? value / 32768.0F : value / 32767.0F);
        }
        return axes;
    }

    @Override
    public void close() {
        if (joystick != 0L) {
            SDLJoystick.SDL_CloseJoystick(joystick);
            joystick = 0L;
            axes = null;
        }
    }

    static long win32WindowHandle(long window) {
        int properties = SDLVideo.SDL_GetWindowProperties(window);
        return SDLProperties.SDL_GetPointerProperty(properties, SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0L);
    }
}

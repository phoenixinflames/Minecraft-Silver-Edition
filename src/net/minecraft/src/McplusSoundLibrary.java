package net.minecraft.src;

import java.lang.reflect.Field;
import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.LWJGLException;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import paulscode.sound.Channel;
import paulscode.sound.SoundSystemConfig;
import paulscode.sound.SoundSystemException;
import paulscode.sound.libraries.LibraryLWJGLOpenAL;

/**
 * The game's OpenAL library, started without a list of wishes. LWJGL 2 hands over that list (AL.create()) from its end
 * instead of its start, so OpenAL read whatever lay behind it until a zero: now and then into memory that isn't there,
 * and the game crashed at startup.
 */
public class McplusSoundLibrary extends LibraryLWJGLOpenAL {
    public McplusSoundLibrary() throws SoundSystemException {
    }

    /** Asked before it is made (in place of the parent's, which starts OpenAL to find out): init says so when it can't. */
    public static boolean libraryCompatible() {
        return true;
    }

    /** As the parent's and its parent's, but for how OpenAL starts. */
    @Override
    public void init() throws SoundSystemException {
        try {
            AL.create(null, -1, 60, false); // (-1: no list)
        } catch (LWJGLException e) {
            throw new SoundSystemException(e.getMessage(), SoundSystemException.LIBRARY_NULL);
        }
        this.listen("listenerPositionAL", AL10.AL_POSITION, this.listener.position.x, this.listener.position.y, this.listener.position.z);
        this.listen("listenerOrientation", AL10.AL_ORIENTATION, this.listener.lookAt.x, this.listener.lookAt.y, this.listener.lookAt.z,
            this.listener.up.x, this.listener.up.y, this.listener.up.z);
        this.listen("listenerVelocity", AL10.AL_VELOCITY, 0.0F, 0.0F, 0.0F);
        AL10.alDopplerFactor(SoundSystemConfig.getDopplerFactor());
        AL10.alDopplerVelocity(SoundSystemConfig.getDopplerVelocity());
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            throw new SoundSystemException("OpenAL did not start properly", SoundSystemException.LIBRARY_NULL);
        }
        for (int i = 0; i < SoundSystemConfig.getNumberStreamingChannels(); i++) {
            Channel c = this.createChannel(1);
            if (c == null) {
                break;
            }
            this.streamingChannels.add(c);
        }
        for (int i = 0; i < SoundSystemConfig.getNumberNormalChannels(); i++) {
            Channel c = this.createChannel(0);
            if (c == null) {
                break;
            }
            this.normalChannels.add(c);
        }
    }

    /** The parent keeps the listener in private buffers of its own. */
    private void listen(String field, int what, float... values) throws SoundSystemException {
        FloatBuffer b = BufferUtils.createFloatBuffer(values.length);
        b.put(values).flip();
        try {
            Field f = LibraryLWJGLOpenAL.class.getDeclaredField(field);
            f.setAccessible(true);
            f.set(this, b);
        } catch (ReflectiveOperationException e) {
            throw new SoundSystemException(e.toString(), SoundSystemException.LIBRARY_NULL);
        }
        AL10.alListener(what, b);
    }
}

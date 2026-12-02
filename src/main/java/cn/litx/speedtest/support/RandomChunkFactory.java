package cn.litx.speedtest.support;

import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/**
 * Produces one incompressible chunk that can be reused for every download
 * response. The array is never mutated after construction, so wrapping it in
 * multiple {@code DataBuffer}s is safe.
 */
@Component
public class RandomChunkFactory {

    public static final int CHUNK_SIZE = 1024 * 1024;

    private final byte[] chunk = new byte[CHUNK_SIZE];

    public RandomChunkFactory() {
        ThreadLocalRandom.current().nextBytes(chunk);
    }

    public byte[] chunk() {
        return chunk;
    }

    public byte[] tail(int length) {
        if (length <= 0) {
            return new byte[0];
        }
        if (length >= CHUNK_SIZE) {
            return chunk;
        }
        return Arrays.copyOf(chunk, length);
    }
}
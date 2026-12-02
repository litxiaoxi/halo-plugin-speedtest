package cn.litx.speedtest.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class RandomChunkFactoryTest {

    @Test
    void createsReusableIncompressibleChunkAndTail() {
        RandomChunkFactory factory = new RandomChunkFactory();

        assertEquals(RandomChunkFactory.CHUNK_SIZE, factory.chunk().length);
        assertFalse(Arrays.equals(new byte[RandomChunkFactory.CHUNK_SIZE], factory.chunk()));

        assertEquals(16, factory.tail(16).length);
        assertEquals(0, factory.tail(0).length);
        assertEquals(RandomChunkFactory.CHUNK_SIZE, factory.tail(RandomChunkFactory.CHUNK_SIZE).length);
    }
}
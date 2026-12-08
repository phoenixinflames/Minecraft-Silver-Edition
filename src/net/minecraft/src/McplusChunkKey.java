package net.minecraft.src;

/** mcplus: Long-like chunk key with a well-mixed hash (Long.hashCode collides on x ^ z). */
final class McplusChunkKey {
    final long key;

    McplusChunkKey(long key) {
        this.key = key;
    }

    @Override
    public int hashCode() {
        long h = this.key * 0x9E3779B97F4A7C15L;
        return (int)(h ^ h >>> 32);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof McplusChunkKey && ((McplusChunkKey)o).key == this.key;
    }
}

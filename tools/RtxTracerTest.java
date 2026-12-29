package nova.visuals;

/** Run with -ea and the Minecraft classpath. Ensure the actual cached rays cover the sphere. */
public final class RtxTracerTest {
    public static void main(String[] args) throws Exception {
        var field = RtxTracer.class.getDeclaredField("SPHERES");
        field.setAccessible(true);
        for (float[][] rays : (float[][][]) field.get(null)) {
            int octants = 0;
            double x = 0, y = 0, z = 0;
            for (float[] ray : rays) {
                float a = ray[0], b = ray[1], c = ray[2];
                assert Math.abs(a*a + b*b + c*c - 1) < 1e-5;
                x += a;
                y += b;
                z += c;
                octants |= 1 << ((a > 0 ? 1 : 0) | (b > 0 ? 2 : 0) | (c > 0 ? 4 : 0));
            }
            double bias = Math.sqrt(x*x + y*y + z*z) / rays.length;
            System.out.printf("%d rays, %d octants, bias %.5f%n", rays.length, Integer.bitCount(octants), bias);
            assert octants == 255;
            assert bias < 0.05;
        }
    }
}

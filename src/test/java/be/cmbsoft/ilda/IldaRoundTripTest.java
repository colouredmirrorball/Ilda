package be.cmbsoft.ilda;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A frame written to an ILDA file and read back has its points where they were.
 */
class IldaRoundTripTest
{
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 4, 5})
    void pointsKeepTheirPosition(int format,
        @TempDir
        Path folder)
    {
        IldaFrame frame = new IldaFrame();
        frame.addPoint(new IldaPoint(0.25f, -0.5f, 0.75f, 255, 0, 0, false));   // above the centre
        frame.addPoint(new IldaPoint(-0.25f, 0.5f, -0.75f, 0, 255, 0, false));  // below it
        frame.addPoint(new IldaPoint(0, 2, 0, 0, 0, 255, true));                 // outside: clipped to the bottom
        File file = folder.resolve("frame.ild").toFile();

        IldaWriter.writeFile(file.getAbsolutePath(), List.of(frame), format);
        List<IldaFrame> read = IldaReader.readFile(file);

        assertEquals(1, read.size());
        List<IldaPoint> points = read.get(0).getPoints();
        assertEquals(3, points.size());
        boolean threeD = format == 0 || format == 4;
        assertPosition(0.25f, -0.5f, threeD ? 0.75f : 0, points.get(0));
        assertPosition(-0.25f, 0.5f, threeD ? -0.75f : 0, points.get(1));
        assertPosition(0, 1, 0, points.get(2));
    }

    private static void assertPosition(float x, float y, float z, IldaPoint point)
    {
        assertEquals(x, point.getX(), 1e-3, "x");
        assertEquals(y, point.getY(), 1e-3, "y");
        assertEquals(z, point.getZ(), 1e-3, "z");
    }

}

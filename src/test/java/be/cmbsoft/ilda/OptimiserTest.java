package be.cmbsoft.ilda;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OptimiserTest
{
    private static final int WHITE = 0xFFFFFFFF;
    private static final int RED   = 0xFFFF0000;

    private static OptimisationSettings nothing()
    {
        return new OptimisationSettings().setClippingEnabled(false)
                                         .setInterpolateLit(false)
                                         .setInterpolateBlanked(false)
                                         .setBlankDwell(false)
                                         .setReduceData(false);
    }

    private static IldaPoint lit(float x, float y)
    {
        return lit(x, y, WHITE);
    }

    private static IldaPoint lit(float x, float y, int colour)
    {
        IldaPoint point = new IldaPoint(x, y, 0, 255, 255, 255, false);
        point.setColour(colour);
        return point;
    }

    private static IldaPoint blanked(float x, float y)
    {
        return new IldaPoint(x, y, 0, 0, 0, 0, true);
    }

    private static List<IldaPoint> optimise(OptimisationSettings settings, IldaPoint... points)
    {
        return new Optimiser(settings).optimiseSegment(new ArrayList<>(List.of(points)));
    }

    private static void assertPoint(IldaPoint point, float x, float y, boolean blanked)
    {
        assertEquals(x, point.getX(), 1e-6, "x");
        assertEquals(y, point.getY(), 1e-6, "y");
        assertEquals(blanked, point.isBlanked(), "blanked");
    }

    @Nested
    class Dwell
    {
        private static final IldaPoint[] TWO_LINES = {blanked(0, 0), lit(0.5f, 0), lit(1, 0), blanked(1, 1),
            lit(0, 1)};

        private int index;

        @Test
        void addsBlankedPointsWhereTheBeamTurnsOnAndOff()
        {
            List<IldaPoint> result = optimise(nothing().setBlankDwell(true).setBlankDwellAmount(3), TWO_LINES);

            // Turns on: the blanked point where the lit part starts, and copies of it
            assertRepeated(result, 3, 0, 0, true);
            assertRepeated(result, 1, 0.5f, 0, false);
            // Turns off: the lit end point, then blanked copies of it
            assertRepeated(result, 1, 1, 0, false);
            assertRepeated(result, 3, 1, 0, true);
            // On again at the end of the jump
            assertRepeated(result, 3, 1, 1, true);
            // And off at the end of the frame, which jumps back to the start
            assertRepeated(result, 1, 0, 1, false);
            assertRepeated(result, 3, 0, 1, true);
            assertEquals(index, result.size());
        }

        private void assertRepeated(List<IldaPoint> result, int times, float x, float y, boolean blanked)
        {
            for (int i = 0; i < times; i++)
            {
                assertPoint(result.get(index++), x, y, blanked);
            }
        }

        @Test
        void addsLitPointsBeforeTheBeamTurnsOff()
        {
            List<IldaPoint> result = optimise(nothing().setBlankDwell(true)
                                                       .setBlankDwellAmount(2)
                                                       .setLitDwellAmount(4), TWO_LINES);

            assertRepeated(result, 2, 0, 0, true);
            assertRepeated(result, 1, 0.5f, 0, false);
            assertRepeated(result, 1 + 4, 1, 0, false);
            assertRepeated(result, 2, 1, 0, true);
            assertRepeated(result, 2, 1, 1, true);
            assertRepeated(result, 1 + 4, 0, 1, false);
            assertRepeated(result, 2, 0, 1, true);
            assertEquals(index, result.size());
        }

        @Test
        void addsLitPointsWithoutBlankDwell()
        {
            List<IldaPoint> result = optimise(nothing().setBlankDwell(false).setLitDwellAmount(2), TWO_LINES);

            assertRepeated(result, 1, 0, 0, true);
            assertRepeated(result, 1, 0.5f, 0, false);
            assertRepeated(result, 3, 1, 0, false);
            assertRepeated(result, 1, 1, 1, true);
            assertRepeated(result, 3, 0, 1, false);
            assertEquals(index, result.size());
        }

        @Test
        void keepsLitPointsTheirColour()
        {
            List<IldaPoint> result = optimise(nothing().setLitDwellAmount(2), blanked(0, 0), lit(1, 0, RED));

            assertEquals(4, result.size());
            for (int i = 1; i < 4; i++)
            {
                assertEquals(RED, result.get(i).getColour());
            }
        }

        @Test
        void neverLosesThePointWhereTheBeamTurnsOn()
        {
            List<IldaPoint> result = optimise(nothing().setBlankDwell(true).setBlankDwellAmount(0), TWO_LINES);

            assertEquals(TWO_LINES.length, result.size());
        }

    }

    @Nested
    class CornerDwell
    {
        @Test
        void addsLitPointsAtARightAngle()
        {
            List<IldaPoint> result = optimise(corners(), blanked(0, 0), lit(1, 0, RED), lit(1, 1));

            // sin(45) is 0.71, sin(15) 0.26: (0.71 - 0.26) / (1 - 0.26) of 10 is 6
            assertEquals(3 + 6, result.size());
            assertEquals(1 + 6, copiesOf(result, 1, 0));
            for (int i = 1; i <= 7; i++)
            {
                assertPoint(result.get(i), 1, 0, false);
                assertEquals(RED, result.get(i).getColour());
            }
            assertPoint(result.get(8), 1, 1, false);
        }

        private OptimisationSettings corners()
        {
            return nothing().setCornerDwellAmount(10).setCornerDwellAngle(30);
        }

        private int copiesOf(List<IldaPoint> result, float x, float y)
        {
            int count = 0;
            for (IldaPoint point : result)
            {
                if (point.getX() == x && point.getY() == y && !point.isBlanked())
                {
                    count++;
                }
            }
            return count;
        }

        @Test
        void addsTheMostWhereTheLineTurnsBack()
        {
            List<IldaPoint> result = optimise(corners(), blanked(0, 0), lit(1, 0), lit(0, 0));

            assertEquals(1 + 10, copiesOf(result, 1, 0));
        }

        @Test
        void addsNothingBelowTheAngle()
        {
            // Turns by 26.6 degrees
            List<IldaPoint> result = optimise(corners(), blanked(0, 0), lit(1, 0), lit(2, 0.5f));

            assertEquals(3, result.size());
        }

        @Test
        void addsNothingToACurve()
        {
            // A circle of 36 points turns by 10 degrees at every point
            IldaPoint[] circle = new IldaPoint[38];
            circle[0] = blanked(1, 0);
            for (int i = 0; i <= 36; i++)
            {
                double angle = Math.toRadians(i * 10);
                circle[i + 1] = lit((float) Math.cos(angle), (float) Math.sin(angle));
            }
            assertEquals(38, optimise(corners(), circle).size());
        }

        @Test
        void addsNothingWhereTheBeamTurnsOnOrOff()
        {
            // The lit line turns back on the jump, but the jump isn't drawn
            List<IldaPoint> result = optimise(corners(), blanked(0, 0), lit(1, 0), blanked(0, 0.1f), lit(1, 0.1f));

            assertEquals(4, result.size());
        }

        @Test
        void countsPointsOnTopOfEachOtherOnce()
        {
            List<IldaPoint> result = optimise(corners(), blanked(0, 0), lit(1, 0, WHITE), lit(1, 0, RED), lit(1, 1));

            assertEquals(4 + 6, result.size());
            // After the last of them
            assertEquals(WHITE, result.get(1).getColour());
            for (int i = 2; i <= 8; i++)
            {
                assertEquals(RED, result.get(i).getColour());
            }
        }

        @Test
        void comesAfterInterpolation()
        {
            // Interpolation adds points along the lines, not at the corner, so the corner still gets its points
            List<IldaPoint> result = optimise(corners().setInterpolateLit(true).setMaxDistLit(0.25f),
                blanked(0, 0), lit(1, 0), lit(1, 1));

            assertEquals(1 + 6, copiesOf(result, 1, 0));
            assertEquals(9 + 6, result.size());
        }

    }

    @Nested
    class OrderParts
    {
        @Test
        void putsThePartsInTheOrderWithTheShortestJumps()
        {
            List<IldaPoint> result = optimise(ordering(),
                blanked(-1, 0), lit(-0.6f, 0),
                blanked(0.6f, 0), lit(1, 0),
                blanked(-0.4f, 0), lit(0.4f, 0));

            assertEquals(6, result.size());
            assertPoint(result.get(0), -1, 0, true);
            assertPoint(result.get(1), -0.6f, 0, false);
            assertPoint(result.get(2), -0.4f, 0, true);
            assertPoint(result.get(3), 0.4f, 0, false);
            assertPoint(result.get(4), 0.6f, 0, true);
            assertPoint(result.get(5), 1, 0, false);
        }

        private OptimisationSettings ordering()
        {
            return nothing().setOrderParts(true);
        }

        @Test
        void drawsPartsTheOtherWayRoundWhenThatIsShorter()
        {
            List<IldaPoint> result = optimise(ordering(),
                blanked(0, 0), lit(0.2f, 0),
                blanked(1, 0), lit(0.3f, 0, RED),
                blanked(1, 0.1f), lit(0, 0.1f));

            assertEquals(6, result.size());
            assertPoint(result.get(0), 0, 0, true);
            assertPoint(result.get(1), 0.2f, 0, false);
            // Reversed: starts where it ended, and keeps its colour
            assertPoint(result.get(2), 0.3f, 0, true);
            assertPoint(result.get(3), 1, 0, false);
            assertEquals(RED, result.get(3).getColour());
            assertPoint(result.get(4), 1, 0.1f, true);
            assertPoint(result.get(5), 0, 0.1f, false);
        }

        @Test
        void reversesMultiColouredPartsCorrectly()
        {
            IldaPoint[] points = {blanked(0, 0), lit(0.1f, 0),
                blanked(1, 0), lit(0.6f, 0, RED), lit(0.2f, 0, WHITE),
                blanked(1, 0.1f), lit(0, 0.1f)};
            List<IldaPoint> result = optimise(ordering(), points.clone());

            assertEquals(litLines(List.of(points)), litLines(result));
            // The red line now arrives at 1,0, the white one at 0.6,0
            assertPoint(result.get(2), 0.2f, 0, true);
            assertEquals(WHITE, result.get(3).getColour());
            assertEquals(RED, result.get(4).getColour());
        }

        /**
         * Every lit line as "from-to colour", the same whichever way round it's drawn.
         */
        private Set<String> litLines(List<IldaPoint> points)
        {
            Set<String> lines = new HashSet<>();
            for (int i = 1; i < points.size(); i++)
            {
                IldaPoint point = points.get(i);
                if (!point.isBlanked())
                {
                    String from = points.get(i - 1).getX() + "," + points.get(i - 1).getY();
                    String to   = point.getX() + "," + point.getY();
                    lines.add((from.compareTo(to) < 0 ? from + "-" + to : to + "-" + from) + " " + point.getColour());
                }
            }
            return lines;
        }

        @Test
        void keepsEveryLitLine()
        {
            // Scattered lines in two colours
            List<IldaPoint>  points = new ArrayList<>();
            java.util.Random random = new java.util.Random(42);
            for (int i = 0; i < 30; i++)
            {
                points.add(blanked(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1));
                points.add(lit(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, i % 2 == 0 ? RED : WHITE));
                points.add(lit(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, WHITE));
            }
            List<IldaPoint> result = optimise(ordering(), points.toArray(new IldaPoint[0]));

            assertEquals(litLines(points), litLines(result));
            assertTrue(jumps(result) < jumps(points), jumps(result) + " should be shorter than " + jumps(points));
        }

        private double jumps(List<IldaPoint> points)
        {
            double length = 0;
            for (int i = 0; i < points.size(); i++)
            {
                IldaPoint point = points.get(i);
                if (point.isBlanked())
                {
                    IldaPoint previous = points.get(Math.floorMod(i - 1, points.size()));
                    length += previous.getPosition().dist(point.getPosition());
                }
            }
            return length;
        }

        @Test
        void leavesAFrameThatIsAlreadyInOrderAlone()
        {
            IldaPoint[] points = {blanked(-1, 0), lit(-0.6f, 0), blanked(-0.5f, 0), blanked(-0.4f, 0),
                lit(0.4f, 0)};
            List<IldaPoint> result = optimise(ordering(), points.clone());

            // Blanked points between the parts included
            assertEquals(List.of(points), result);
        }

    }

    @Nested
    class ColourShift
    {
        private final IldaPoint[] line = {blanked(0, 0), lit(0.5f, 0, RED), lit(1, 0, WHITE), blanked(1, 1)};

        @Test
        void delaysTheColours()
        {
            assertColours(optimise(nothing().setColourShift(1), line), line[3], line[0], line[1], line[2]);
        }

        private void assertColours(List<IldaPoint> result, IldaPoint... expected)
        {
            assertEquals(line.length, result.size());
            for (int i = 0; i < line.length; i++)
            {
                // Positions stay, colours move
                assertPoint(result.get(i), line[i].getX(), line[i].getY(), expected[i].isBlanked());
                assertEquals(expected[i].getColour(), result.get(i).getColour(), "colour " + i);
            }
        }

        @Test
        void bringsTheColoursForward()
        {
            assertColours(optimise(nothing().setColourShift(-1), line), line[1], line[2], line[3], line[0]);
        }

        @Test
        void wrapsAroundShortFrames()
        {
            assertColours(optimise(nothing().setColourShift(6), line), line[2], line[3], line[0], line[1]);
        }

        @Test
        void leavesTheOriginalPointsAlone()
        {
            optimise(nothing().setColourShift(1), line);

            assertTrue(line[0].isBlanked());
            assertEquals(RED, line[1].getColour());
            assertFalse(line[1].isBlanked());
        }

        @Test
        void comesAfterTheDwellPoints()
        {
            // The lit end dwell is shifted along with the line: the colours arrive a point later, so the laser is
            // still on for the first point of the jump, when the scanners are still at the end of the line
            List<IldaPoint> result = optimise(nothing().setLitDwellAmount(1).setColourShift(1),
                blanked(0, 0), lit(1, 0), blanked(1, 1));

            assertEquals(4, result.size());
            assertPoint(result.get(1), 1, 0, true);
            assertPoint(result.get(2), 1, 0, false);
            assertPoint(result.get(3), 1, 1, false);
        }

    }

    @Nested
    class Interpolation
    {
        @Test
        void spacesPointsEvenlyWithoutRepeatingTheEndPoint()
        {
            List<IldaPoint> result = optimise(nothing().setInterpolateLit(true).setMaxDistLit(0.25f),
                lit(0, 0), lit(1, 0));

            assertEquals(5, result.size());
            for (int i = 0; i < result.size(); i++)
            {
                assertPoint(result.get(i), i * 0.25f, 0, false);
            }
        }

        @Test
        void usesTheStepOfTheSegmentNotOfThePointBeforeIt()
        {
            // A lit line right after a jump: interpolated with the lit step, the jump with the blanked one
            List<IldaPoint> result = optimise(nothing().setInterpolateLit(true)
                                                       .setMaxDistLit(0.25f)
                                                       .setInterpolateBlanked(true)
                                                       .setMaxDistBlank(2),
                blanked(0, 0), lit(1, 0), blanked(1, 1));

            assertEquals(6, result.size());
            assertPoint(result.get(1), 0.25f, 0, false);
            assertPoint(result.get(4), 1, 0, false);
            assertPoint(result.get(5), 1, 1, true);
        }

    }

    @Nested
    class ReduceData
    {
        @Test
        void removesPointsInTheMiddleOfAStraightLine()
        {
            List<IldaPoint> result = optimise(nothing().setReduceData(true).setReduceDataAngle(0),
                lit(0, 0), lit(0.25f, 0), lit(0.5f, 0), lit(1, 0));

            assertEquals(2, result.size());
            assertPoint(result.get(0), 0, 0, false);
            assertPoint(result.get(1), 1, 0, false);
        }

        @Test
        void keepsCorners()
        {
            List<IldaPoint> result = optimise(nothing().setReduceData(true).setReduceDataAngle(5),
                lit(0, 0), lit(0.5f, 0), lit(0.5f, 0.5f));

            assertEquals(3, result.size());
        }

        @Test
        void keepsPointsWhereTheBeamTurnsBack()
        {
            List<IldaPoint> result = optimise(nothing().setReduceData(true).setReduceDataAngle(45),
                lit(0, 0), lit(1, 0), lit(0, 0));

            assertEquals(3, result.size());
        }

        @Test
        void removesPointsWithinTheAngle()
        {
            // The line turns by about 2.3 degrees at the middle point
            OptimisationSettings settings = nothing().setReduceData(true);
            assertEquals(2, optimise(settings.setReduceDataAngle(3), lit(0, 0), lit(0.5f, 0.01f), lit(1, 0)).size());
            assertEquals(3, optimise(settings.setReduceDataAngle(2), lit(0, 0), lit(0.5f, 0.01f), lit(1, 0)).size());
        }

        @Test
        void keepsColourChanges()
        {
            List<IldaPoint> result = optimise(nothing().setReduceData(true).setReduceDataAngle(0),
                lit(0, 0), lit(0.5f, 0, WHITE), lit(1, 0, RED));

            assertEquals(3, result.size());
        }

        @Test
        void keepsWhereTheBeamTurnsOnOrOff()
        {
            List<IldaPoint> result = optimise(nothing().setReduceData(true).setReduceDataAngle(0),
                blanked(0, 0), blanked(0.25f, 0), blanked(0.5f, 0), lit(1, 0), lit(1.5f, 0), blanked(2, 0));

            // Gone: the middle of the jump and of the lit line. Kept: the end of the jump, where the beam turns on,
            // and the end of the lit line, where it turns off.
            assertEquals(4, result.size());
            assertPoint(result.get(0), 0, 0, true);
            assertPoint(result.get(1), 0.5f, 0, true);
            assertPoint(result.get(2), 1.5f, 0, false);
            assertPoint(result.get(3), 2, 0, true);
        }

        @Test
        void ignoresTheColourOfBlankedPoints()
        {
            IldaPoint middle = blanked(0.5f, 0);
            middle.setColour(RED);
            List<IldaPoint> result = optimise(nothing().setReduceData(true).setReduceDataAngle(0),
                blanked(0, 0), middle, blanked(1, 0));

            assertEquals(2, result.size());
        }

        @Test
        void keepsRepeatedPoints()
        {
            List<IldaPoint> result = optimise(nothing().setReduceData(true).setReduceDataAngle(0),
                lit(0, 0), lit(0.5f, 0), lit(0.5f, 0), lit(1, 0));

            assertEquals(4, result.size());
        }

        @Test
        void doesNotFlattenACurve()
        {
            // A half circle of 180 points, one degree apart, with up to two degrees of tolerance
            IldaPoint[] points = new IldaPoint[181];
            for (int i = 0; i <= 180; i++)
            {
                double angle = Math.toRadians(i);
                points[i] = lit((float) Math.cos(angle), (float) Math.sin(angle));
            }
            List<IldaPoint> result = optimise(nothing().setReduceData(true).setReduceDataAngle(2), points);

            assertTrue(result.size() < 181, "some points removed");
            assertTrue(result.size() > 30, "but the curve keeps its shape: " + result.size() + " points");
            for (int i = 1; i < result.size(); i++)
            {
                float step = result.get(i - 1).getPosition().dist(result.get(i).getPosition());
                assertTrue(step < 0.1f, "no long chords, found one of " + step);
            }
        }

        @Test
        void happensBeforeInterpolation()
        {
            // Unevenly spaced points on a line come out evenly spaced
            List<IldaPoint> result = optimise(nothing().setReduceData(true)
                                                       .setReduceDataAngle(0)
                                                       .setInterpolateLit(true)
                                                       .setMaxDistLit(0.3f),
                lit(0, 0), lit(0.1f, 0), lit(0.15f, 0), lit(1, 0));

            assertEquals(5, result.size());
            for (int i = 0; i < result.size(); i++)
            {
                assertPoint(result.get(i), i * 0.25f, 0, false);
            }
        }

    }

}

package be.cmbsoft.ilda;

import static java.lang.Math.max;
import static java.lang.Math.min;
import java.util.ArrayList;
import java.util.List;

import processing.core.PVector;

/**
 * Optimises a frame or frame segments according to its OptimisationSettings.
 */
public class Optimiser
{

    // Squared distance below which two points count as on top of each other: well below the resolution of the ILDA
    // format (2 / 65536)
    private static final double MIN_LENGTH_SQ = 1e-12;

    private OptimisationSettings settings;

    public Optimiser(OptimisationSettings settings)
    {
        this.settings = settings;
    }

    public OptimisationSettings getSettings()
    {
        return settings;
    }

    public void setSettings(OptimisationSettings settings)
    {
        this.settings = settings;
    }

    public static void clip(List<IldaPoint> points, float left, float up, float right, float down,
        List<IldaPoint> output)
    {
        clip(points, left, up, right, down, 1, -1, output);
    }

    /**
     * Puts the lit parts of the frame in an order, and direction, that makes the blanked jumps between them short:
     * starting with the first part, every next part is the one that starts or ends closest to where the previous one
     * ended (nearest neighbour). The jump from the end of the frame back to its start counts too, as the frame is
     * played in a loop. The first part stays first, so the frame starts where it did.
     * <p>
     * The blanked points between parts are left out, as the jumps change: interpolation fills the new ones in. When
     * the frame doesn't get shorter jumps this way, it's returned as it was, blanked points and all.
     *
     * @return the same list when nothing changed, a new one otherwise
     */
    private static List<IldaPoint> orderParts(List<IldaPoint> points)
    {
        List<Part> parts = findLitParts(points);
        if (parts.size() < 2)
        {
            // In a loop, a single part has the same jump either way round
            return points;
        }
        List<Part> remaining = new ArrayList<>(parts.subList(1, parts.size()));
        List<Part> ordered   = new ArrayList<>(parts.size());
        ordered.add(parts.get(0));
        PVector position = parts.get(0).end();
        while (!remaining.isEmpty())
        {
            int     closest  = 0;
            boolean reverse  = false;
            double  distance = Double.MAX_VALUE;
            for (int i = 0; i < remaining.size(); i++)
            {
                Part   part    = remaining.get(i);
                double toStart = distanceSquared(position, part.start());
                double toEnd   = distanceSquared(position, part.end());
                if (toStart < distance)
                {
                    closest = i;
                    reverse = false;
                    distance = toStart;
                }
                if (toEnd < distance)
                {
                    closest = i;
                    reverse = true;
                    distance = toEnd;
                }
            }
            Part next = remaining.remove(closest);
            if (reverse)
            {
                next = next.reversed();
            }
            ordered.add(next);
            position = next.end();
        }
        if (jumpLength(ordered) >= jumpLength(parts) - 1e-6)
        {
            return points;
        }
        List<IldaPoint> output = new ArrayList<>(points.size());
        ordered.forEach(part -> output.addAll(part.points()));
        return output;
    }

    /**
     * Removes points in the middle of a straight line, when both parts of the line look the same (same colour, or
     * both blanked). "Straight" means the direction changes by at most
     * {@link OptimisationSettings#getReduceDataAngle()}
     * at the point; floating point positions are rarely exactly on a line, hence the angle. The direction is measured
     * from the last point that was kept, so a gentle curve isn't flattened into one long line: after a few removed
     * points the angle to the next point grows past the limit and a point is kept.
     * <p>
     * A point on top of its neighbour (a dwell point) is always kept, and so are the first and last point.
     */
    private List<IldaPoint> reduce(List<IldaPoint> points)
    {
        if (points.size() < 3)
        {
            return new ArrayList<>(points);
        }
        // Up to (not including) 90 degrees: anything more would also remove points where the beam turns back
        double          angle  = Math.toRadians(max(0f, min(settings.getReduceDataAngle(), 89f)));
        double          minCos = Math.cos(angle);
        List<IldaPoint> output = new ArrayList<>(points.size());
        IldaPoint       kept   = points.get(0);
        output.add(kept);
        for (int i = 1; i < points.size() - 1; i++)
        {
            IldaPoint point = points.get(i);
            if (!isRemovable(kept, point, points.get(i + 1), minCos))
            {
                output.add(point);
                kept = point;
            }
        }
        output.add(points.get(points.size() - 1));
        return output;
    }

    private List<IldaPoint> interpolate(List<IldaPoint> points, float maxDistBlankSQ, float maxDistLitSQ)
    {
        List<IldaPoint> output = new ArrayList<>();
        if (points.size() > 1)
        {
            output.add(points.get(0));
            for (int i = 1; i < points.size(); i++)
            {
                IldaPoint previousPoint = points.get(i - 1);
                IldaPoint point         = points.get(i);

                float distancePreviousSQ = calculateDistanceSquared(previousPoint, point);
                if (settings.interpolateBlanked && point.blanked && distancePreviousSQ > maxDistBlankSQ ||
                    settings.interpolateLit && !point.blanked && distancePreviousSQ > maxDistLitSQ)
                {
                    // The segment arriving at a point has that point's state, so its step goes by the point too
                    double dist    = Math.sqrt(distancePreviousSQ);
                    double maxDist = point.blanked ? settings.maxDistBlank : settings.maxDistLit;
                    // Evenly spaced, no step longer than maxDist, and no extra point on top of the end point
                    int steps = (int) Math.ceil(dist / maxDist);

                    for (int j = 1; j < steps; j++)
                    {
                        IldaPoint newPoint = new IldaPoint(point);
                        float factor = (float) j / steps;
                        newPoint.setPosition(previousPoint.getX() + (point.getX() - previousPoint.getX()) * factor,
                            previousPoint.getY() + (point.getY() - previousPoint.getY()) * factor,
                            previousPoint.getZ() + (point.getZ() - previousPoint.getZ()) * factor);
                        output.add(newPoint);
                    }
                }
                output.add(point);

            }
        }
        else
        {
            output.addAll(points);
        }

        return output;
    }

    /**
     * Adds lit copies of the points where a lit line turns a corner, so the scanners can slow down, turn and speed up
     * again without rounding the corner off. Sharper corners need more time, so they get more points: the change in
     * velocity at a corner, for a constant speed, goes with sin(turn / 2), which is 0 for a straight line and 1 for
     * turning back. Turns up to {@link OptimisationSettings#getCornerDwellAngle()} get nothing, and from there the
     * amount rises gradually up to {@link OptimisationSettings#getCornerDwellAmount()} for turning back.
     * <p>
     * That threshold is what tells corners and curves apart. A curve turns a little at every point (a circle of 36
     * points turns 10 degrees at each), a corner turns a lot at a single one. Interpolation only adds points on
     * straight lines, so it doesn't change the turns. A curve drawn with so few points that each turns more than the
     * threshold is drawn as a polygon by the scanners too, and gets its corners sharpened like one.
     * <p>
     * Only corners within a lit part count: where the beam turns on or off, the blank and lit dwell take care of it.
     * Points on top of each other (dwell points, colour changes) count as one point, at the last of them.
     */
    private List<IldaPoint> cornerDwell(List<IldaPoint> points)
    {
        int             size      = points.size();
        double          threshold = Math.sin(Math.toRadians(max(0f, min(settings.cornerDwellAngle, 179f)) / 2));
        List<IldaPoint> output    = new ArrayList<>(size);
        for (int i = 0; i < size; i++)
        {
            IldaPoint point = points.get(i);
            output.add(point);
            if (point.blanked || i == 0 || i == size - 1)
            {
                continue;
            }
            IldaPoint next = points.get(i + 1);
            if (next.blanked || calculateDistanceSquared(point, next) < MIN_LENGTH_SQ)
            {
                // The beam turns off after this point, or a point on top of this one comes next
                continue;
            }
            // Back to the first point somewhere else, as long as the line arriving there is lit
            int previous = i - 1;
            while (previous > 0 && !points.get(previous).blanked
                && calculateDistanceSquared(points.get(previous), point) < MIN_LENGTH_SQ)
            {
                previous--;
            }
            IldaPoint from = points.get(previous);
            if (calculateDistanceSquared(from, point) < MIN_LENGTH_SQ)
            {
                continue;
            }
            double sharpness = sinHalfTurn(from, point, next);
            if (sharpness > threshold)
            {
                int amount = (int) Math.round(
                    settings.cornerDwellAmount * (sharpness - threshold) / (1 - threshold));
                for (int j = 0; j < amount; j++)
                {
                    output.add(new IldaPoint(point));
                }
            }
        }
        return output;
    }

    /**
     * Adds dwell points where the beam turns on and off, so the scanners can keep up:
     * <ul>
     *     <li>where it turns on: {@link OptimisationSettings#getBlankDwellAmount() blanked points}, so the scanners
     *     get there before the laser lights up (also at the start of the frame, as it's reached with a jump);</li>
     *     <li>where it turns off (also at the end of the frame): first {@link OptimisationSettings#getLitDwellAmount()
     *     lit points}, so the scanners reach the end of the line before the laser goes off, then blanked points, so
     *     they settle before jumping away.</li>
     * </ul>
     * The blanked state of a point says whether the segment arriving at it is lit, so the beam turns on after a
     * blanked point that's followed by a lit one, and off after a lit point that's followed by a blanked one.
     */
    private List<IldaPoint> dwell(List<IldaPoint> points)
    {
        int             blankAmount = settings.blankDwell ? settings.blankDwellAmount : 0;
        int             litAmount   = settings.litDwellAmount;
        List<IldaPoint> output      = new ArrayList<>();
        if (points.size() == 1)
        {
            // A lone point (eg. a beam) still needs to be displayed, and gets no lit dwell: it's all dwell
            IldaPoint point = points.get(0);
            if (point.blanked)
            {
                output.add(point);
                addCopies(point, output, blankAmount - 1, true);
            }
            else
            {
                addCopies(point, output, blankAmount, true);
                output.add(point);
            }
            return output;
        }
        for (int i = 0; i < points.size(); i++)
        {
            IldaPoint point = points.get(i);
            IldaPoint next  = i + 1 < points.size() ? points.get(i + 1) : null;
            if (point.blanked)
            {
                output.add(point);
                if (i == 0 || next != null && !next.blanked)
                {
                    // The point itself counts as one of the dwell points
                    addCopies(point, output, blankAmount - 1, true);
                }
            }
            else
            {
                if (i == 0)
                {
                    // Reached with a jump from the end of the previous frame
                    addCopies(point, output, blankAmount, true);
                }
                output.add(point);
                if (next == null || next.blanked)
                {
                    addCopies(point, output, litAmount, false);
                    addCopies(point, output, blankAmount, true);
                }
            }
        }
        return output;
    }

    /**
     * Moves the colours (including blanking) along the points, so every point gets the colour of the point
     * {@code shift} places earlier: positive delays the colours, negative brings them forward. The frame is played
     * in a loop, so colours shifted past one end come back in at the other.
     * <p>
     * Makes new points: the originals may be shared with other frames (or other outputs, with a different shift).
     */
    private static List<IldaPoint> shiftColours(List<IldaPoint> points, int shift)
    {
        int             size   = points.size();
        List<IldaPoint> output = new ArrayList<>(size);
        for (int i = 0; i < size; i++)
        {
            IldaPoint source = points.get(Math.floorMod(i - shift, size));
            IldaPoint point  = new IldaPoint(points.get(i));
            point.colour = source.colour;
            point.blanked = source.blanked;
            point.palIndex = source.palIndex;
            output.add(point);
        }
        return output;
    }

    /**
     * The lit parts of a frame, in order. A part that starts the frame lit starts where its first point is.
     */
    private static List<Part> findLitParts(List<IldaPoint> points)
    {
        List<Part> parts = new ArrayList<>();
        int        i     = 0;
        while (i < points.size())
        {
            if (points.get(i).blanked)
            {
                i++;
                continue;
            }
            int first = i;
            while (i < points.size() && !points.get(i).blanked)
            {
                i++;
            }
            List<IldaPoint> part  = new ArrayList<>(i - first + 1);
            IldaPoint       start = new IldaPoint(points.get(Math.max(first - 1, 0)));
            start.blanked = true;
            part.add(start);
            part.addAll(points.subList(first, i));
            parts.add(new Part(part));
        }
        return parts;
    }

    private static double distanceSquared(PVector a, PVector b)
    {
        double dx = (double) a.x - b.x;
        double dy = (double) a.y - b.y;
        double dz = (double) a.z - b.z;
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * The length of all blanked jumps between the parts, including the one from the last back to the first.
     */
    private static double jumpLength(List<Part> parts)
    {
        double length = 0;
        for (int i = 0; i < parts.size(); i++)
        {
            length += Math.sqrt(distanceSquared(parts.get(i).end(), parts.get((i + 1) % parts.size()).start()));
        }
        return length;
    }

    /**
     * Whether a point can be left out, so a line goes from the previous point straight to the next one.
     */
    private static boolean isRemovable(IldaPoint previous, IldaPoint point, IldaPoint next, double minCos)
    {
        // The segment arriving at a point is drawn in that point's colour, so without the point the whole line is
        // drawn like the segment arriving at the next one: the segment arriving at the point must look the same
        if (point.blanked != next.blanked || !point.blanked && point.colour != next.colour)
        {
            return false;
        }
        double ax      = (double) point.getX() - previous.getX();
        double ay      = (double) point.getY() - previous.getY();
        double az      = (double) point.getZ() - previous.getZ();
        double bx      = (double) next.getX() - point.getX();
        double by      = (double) next.getY() - point.getY();
        double bz      = (double) next.getZ() - point.getZ();
        double lengthA = ax * ax + ay * ay + az * az;
        double lengthB = bx * bx + by * by + bz * bz;
        if (lengthA < MIN_LENGTH_SQ || lengthB < MIN_LENGTH_SQ)
        {
            // Repeated points are dwell points: they're there on purpose
            return false;
        }
        // cos(angle between the two directions) >= minCos, without dividing
        double dot = ax * bx + ay * by + az * bz;
        return dot > 0 && dot * dot >= minCos * minCos * lengthA * lengthB;
    }

    /**
     * sin(turn / 2), where turn is the change of direction at a point: 0 going straight on, 1 turning back. From
     * cos(turn) with the half angle formula, so no trigonometry is needed.
     */
    private static double sinHalfTurn(IldaPoint previous, IldaPoint point, IldaPoint next)
    {
        double ax  = (double) point.getX() - previous.getX();
        double ay  = (double) point.getY() - previous.getY();
        double az  = (double) point.getZ() - previous.getZ();
        double bx  = (double) next.getX() - point.getX();
        double by  = (double) next.getY() - point.getY();
        double bz  = (double) next.getZ() - point.getZ();
        double dot = ax * bx + ay * by + az * bz;
        double cos = dot / Math.sqrt((ax * ax + ay * ay + az * az) * (bx * bx + by * by + bz * bz));
        return Math.sqrt(Math.max(0, (1 - cos) / 2));
    }

    /**
     * Adds copies of a point (none for an amount of 0 or less), blanked or lit.
     */
    private static void addCopies(IldaPoint originalPoint, List<IldaPoint> output, int amount, boolean blanked)
    {
        for (int i = 0; i < amount; i++)
        {
            IldaPoint copy = new IldaPoint(originalPoint);
            copy.setBlanked(blanked);
            output.add(copy);
        }
    }

    /**
     * A lit part of a frame: where the beam turns on (a blanked point), then the lit points until it turns off.
     */
    private record Part(List<IldaPoint> points)
    {
        PVector start()
        {
            return points.get(0).position;
        }

        PVector end()
        {
            return points.get(points.size() - 1).position;
        }

        /**
         * The same lines, drawn the other way round. The segment arriving at a point is drawn in that point's colour,
         * so reversed, every point takes the colour of the point that came after it.
         */
        Part reversed()
        {
            int             last     = points.size() - 1;
            List<IldaPoint> reversed = new ArrayList<>(points.size());
            IldaPoint       start    = new IldaPoint(points.get(last));
            start.blanked = true;
            reversed.add(start);
            for (int i = last - 1; i >= 0; i--)
            {
                IldaPoint colour = points.get(i + 1);
                IldaPoint point  = new IldaPoint(points.get(i));
                point.colour = colour.colour;
                point.blanked = colour.blanked;
                point.palIndex = colour.palIndex;
                reversed.add(point);
            }
            return new Part(reversed);
        }

    }

    public static void clip(List<IldaPoint> points, float left, float up, float right, float down, float front,
        float back, List<IldaPoint> output)
    {
        for (int index = 0; index < points.size(); index++)
        {
            IldaPoint point = points.get(index);
            boolean in = isIn(point.position, left, up, right, down, front, back);
            if (in)
            {
                // Always keep points in the canvas
                output.add(point);
            }
            if (index == points.size() - 1)
            {
                break;
            }
            IldaPoint nextPoint = points.get(index + 1);
            if (nextPoint.blanked)
            {
                continue;
            }
            double[] visible = findVisibleInterval(point.position, nextPoint.position, left, up, right, down);
            if (visible == null)
            {
                // Lit segment entirely outside the canvas
                continue;
            }
            boolean nextIn = isIn(nextPoint.position, left, up, right, down, front, back);
            double  tIn    = visible[0];
            double  tOut   = visible[1];
            if (!in && !nextIn && tIn >= tOut)
            {
                // Segment only grazes a corner of the canvas, nothing to draw
                continue;
            }
            if (!in)
            {
                // Travel blanked to the point where the segment enters the canvas
                output.add(createPointOnSegment(point, nextPoint, tIn, true, left, up, right, down));
            }
            if (!nextIn && tOut > 0)
            {
                // Draw up to the point where the segment leaves the canvas
                output.add(createPointOnSegment(point, nextPoint, tOut, false, left, up, right, down));
            }
        }
    }

    /**
     * Optimise a list of points according to the settings loaded from the OptimisationSettings
     * object. Note that this will not make a copy of the points, the original points might be adjusted and points can
     * be removed/added to the list! If the original points need to be preserved, make a hard copy first.
     *
     * @param points some points that need to learn how to behave
     * @return the same list of points that should now be safer to scan - no guarantees!
     */

    public List<IldaPoint> optimiseSegment(List<IldaPoint> points)
    {

        if (settings.isClippingEnabled())
        {
            List<IldaPoint> clipped = clip(points);
            points.clear();
            points.addAll(clipped);
        }
        // Before interpolation, which fills in the new jumps
        if (settings.isOrderParts())
        {
            List<IldaPoint> ordered = orderParts(points);
            if (ordered != points)
            {
                points.clear();
                points.addAll(ordered);
            }
        }
        // Before interpolation: that spreads points evenly along the straight lines this leaves
        if (settings.isReduceData())
        {
            List<IldaPoint> reduced = reduce(points);
            points.clear();
            points.addAll(reduced);
        }
        if (settings.interpolateBlanked || settings.interpolateLit)
        {
            float           maxDistBlankSQ = settings.maxDistBlank * settings.maxDistBlank;
            float           maxDistLitSQ   = settings.maxDistLit * settings.maxDistLit;
            List<IldaPoint> interpolated   = interpolate(points, maxDistBlankSQ, maxDistLitSQ);
            points.clear();
            points.addAll(interpolated);
        }
        // After interpolation, which only adds points on straight lines, so it doesn't add corners
        if (settings.cornerDwellAmount > 0)
        {
            List<IldaPoint> cornered = cornerDwell(points);
            points.clear();
            points.addAll(cornered);
        }
        if (settings.blankDwell || settings.litDwellAmount > 0)
        {
            List<IldaPoint> dwelled = dwell(points);
            points.clear();
            points.addAll(dwelled);
        }
        // Last: it works on the points as they're sent
        if (settings.colourShift != 0 && points.size() > 1)
        {
            List<IldaPoint> shifted = shiftColours(points, settings.colourShift);
            points.clear();
            points.addAll(shifted);
        }

        return points;
    }

    private static boolean isIn(PVector position, float left, float up, float right, float down, float front,
        float back)
    {
        float x = position.x;
        float y = position.y;
        float z = position.z;
        return x >= left && x <= right && y <= up && y >= down && z >= back && z <= front;
    }

    /**
     * Removes everything outside the clip bounds. The blanked flag of a point determines whether the segment arriving
     * at that point is lit, so a lit segment crossing the boundary gets a new point at the boundary: a blanked one
     * where it enters the canvas and a lit one where it leaves. New points take the colour of the segment's end point
     * (the one whose colour the segment is drawn in). Blanked segments are never split, as they're invisible anyway.
     */
    private List<IldaPoint> clip(List<IldaPoint> points)
    {
        List<IldaPoint> output     = new ArrayList<>();
        float[]         clipBounds = settings.getClipBounds();
        if (clipBounds == null || clipBounds.length != 4)
        {
            throw new IllegalStateException("Invalid clipping bounds");
        }
        float left  = clipBounds[0];
        float up    = clipBounds[1];
        float right = clipBounds[2];
        float down  = clipBounds[3];
        clip(points, left, up, right, down, output);
        return output;
    }

    /**
     * Liang-Barsky line clipping: finds the part of the segment from p to q that lies inside the bounds.
     *
     * @return {tIn, tOut} so that p + t * (q - p) is inside the bounds for tIn &lt;= t &lt;= tOut, or null if no
     * part of
     * the segment is inside the bounds
     */
    private static double[] findVisibleInterval(PVector p, PVector q, float left, float up, float right, float down)
    {
        double   dx   = (double) q.x - p.x;
        double   dy   = (double) q.y - p.y;
        double[] dirs = {-dx, dx, -dy, dy};
        double[] dist = {(double) p.x - left, (double) right - p.x, (double) p.y - down, (double) up - p.y};
        double   tIn  = 0;
        double   tOut = 1;
        for (int i = 0; i < 4; i++)
        {
            if (dirs[i] == 0)
            {
                // Parallel to this edge: either completely inside or completely outside of it
                if (dist[i] < 0)
                {
                    return null;
                }
                continue;
            }
            double t = dist[i] / dirs[i];
            if (dirs[i] < 0)
            {
                // Entering across this edge
                tIn = max(tIn, t);
            }
            else
            {
                // Leaving across this edge
                tOut = min(tOut, t);
            }
        }
        if (tIn > tOut)
        {
            return null;
        }
        return new double[]{tIn, tOut};
    }

    private static IldaPoint createPointOnSegment(IldaPoint start, IldaPoint end, double t, boolean blanked,
        float left, float up, float right, float down)
    {
        PVector   from     = start.position;
        PVector   to       = end.position;
        IldaPoint newPoint = new IldaPoint(end);
        // Clamp to make sure rounding errors don't put the new point just outside the canvas
        float x = clamp((float) (from.x + t * ((double) to.x - from.x)), left, right);
        float y = clamp((float) (from.y + t * ((double) to.y - from.y)), down, up);
        float z = (float) (from.z + t * ((double) to.z - from.z));
        newPoint.setPosition(x, y, z);
        newPoint.setBlanked(blanked);
        return newPoint;
    }

    private static float clamp(float value, float low, float high)
    {
        return max(low, min(high, value));
    }

    private float calculateDistanceSquared(IldaPoint point1, IldaPoint point2)
    {
        return (point1.getX() - point2.getX()) * (point1.getX() - point2.getX()) +
            (point1.getY() - point2.getY()) * (point1.getY() - point2.getY()) +
            (point1.getZ() - point2.getZ()) * (point1.getZ() - point2.getZ());
    }

}

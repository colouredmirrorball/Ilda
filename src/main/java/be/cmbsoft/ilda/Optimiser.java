package be.cmbsoft.ilda;

import java.util.ArrayList;
import java.util.List;

import processing.core.PVector;

import static java.lang.Math.max;
import static java.lang.Math.min;

/**
 * Optimises a frame or frame segments according to its OptimisationSettings.
 */
public class Optimiser
{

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

    /**
     * Optimise a list of points according to the settings loaded from the OptimisationSettings
     * object. Note that this
     * will not make a copy of the points, the original points might be adjusted and points can
     * be removed/added to the
     * list! If the original points need to be preserved, make a hard copy first.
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
        if (settings.interpolateBlanked || settings.interpolateLit)
        {
            float           maxDistBlankSQ = settings.maxDistBlank * settings.maxDistBlank;
            float           maxDistLitSQ   = settings.maxDistLit * settings.maxDistLit;
            List<IldaPoint> interpolated   = interpolate(points, maxDistBlankSQ, maxDistLitSQ);
            points.clear();
            points.addAll(interpolated);
        }
        if (settings.blankDwell)
        {
            List<IldaPoint> dwelled = dwell(points);
            points.clear();
            points.addAll(dwelled);
        }

        return points;
    }

    private List<IldaPoint> dwell(List<IldaPoint> points)
    {
        List<IldaPoint> output = new ArrayList<>();
        if (points.size() == 1)
        {
            // A lone point (eg. a beam) still needs to be displayed
            IldaPoint point = points.get(0);
            addBlankedPoints(point, output, settings.blankDwellAmount);
            if (!point.blanked)
            {
                output.add(point);
            }
            return output;
        }
        for (int i = 0; i < points.size() - 1; i++)
        {
            IldaPoint point     = points.get(i);
            IldaPoint nextPoint = points.get(i + 1);
            if (i == 0)
            {
                addBlankedPoints(point, output, settings.blankDwellAmount);
                if (!point.blanked)
                {
                    output.add(point);
                }
            }
            else if (point.blanked != nextPoint.blanked)
            {
                if (!point.blanked)
                {
                    output.add(point);
                }
                addBlankedPoints(point, output, settings.blankDwellAmount);
            }
            else
            {
                output.add(point);
            }
        }
        if (points.size() > 1)
        {
            output.add(points.get(points.size() - 1));
        }
        return output;
    }

    private void addBlankedPoints(IldaPoint originalPoint, List<IldaPoint> output, int amount)
    {
        IldaPoint copy = new IldaPoint(originalPoint);
        copy.setBlanked(true);
        for (int i = 0; i < amount; i++)
        {
            output.add(copy);
        }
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
                    List<IldaPoint> addedPoints       = new ArrayList<>();
                    double          dist              = Math.sqrt(distancePreviousSQ);
                    double          maxDist           =
                        previousPoint.blanked ? settings.maxDistBlank : settings.maxDistLit;
                    int             addedPointsAmount = (int) (dist / maxDist);

                    for (int j = 1; j <= addedPointsAmount; j++)
                    {
                        IldaPoint newPoint = new IldaPoint(point);
                        float     factor   = (float) (1 - (dist - j * maxDist) / dist);
                        newPoint.setPosition(previousPoint.getX() + (point.getX() - previousPoint.getX()) * factor,
                            previousPoint.getY() + (point.getY() - previousPoint.getY()) * factor,
                            previousPoint.getZ() + (point.getZ() - previousPoint.getZ()) * factor);
                        addedPoints.add(j - 1, newPoint);
                    }
                    output.addAll(addedPoints);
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
        for (int index = 0; index < points.size(); index++)
        {
            IldaPoint point = points.get(index);
            boolean   in    = isIn(point.position, left, up, right, down);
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
            boolean nextIn = isIn(nextPoint.position, left, up, right, down);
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
        return output;
    }

    private static boolean isIn(PVector position, float left, float up, float right, float down)
    {
        float x = position.x;
        float y = position.y;
        return x >= left && x <= right && y <= up && y >= down;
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

    private void addAngleDwellPoints(List<IldaPoint> points, int i, IldaPoint previousPoint, IldaPoint point,
        IldaPoint nextPoint, float distancePreviousSQ)
    {
        if (nextPoint == null) {return;}
        float distanceNextSQ         = calculateDistanceSquared(point, nextPoint);
        float distancePreviousNextSQ = calculateDistanceSquared(previousPoint, nextPoint);
        float factor                 = (distancePreviousSQ + distanceNextSQ) / distancePreviousNextSQ;
        int   dwellPoints            = (int) (settings.angleDwellFactor * factor);
        for (int dwellPoint = 0; dwellPoint < dwellPoints; dwellPoint++)
        {
            points.add(i, new IldaPoint(point));
        }

    }

    private float calculateDistanceSquared(IldaPoint point1, IldaPoint point2)
    {
        return (point1.getX() - point2.getX()) * (point1.getX() - point2.getX()) +
            (point1.getY() - point2.getY()) * (point1.getY() - point2.getY()) +
            (point1.getZ() - point2.getZ()) * (point1.getZ() - point2.getZ());
    }

}

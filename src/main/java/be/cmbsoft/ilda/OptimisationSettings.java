package be.cmbsoft.ilda;

import processing.data.FloatList;
import processing.data.JSONArray;
import processing.data.JSONObject;

/**
 * Bundles all optimisation settings, so they are easily shared across the package and easily
 * transported to other
 * projects. You can create a settings file for each projector and load it in all your sketches
 * and projects without
 * having to recreate the settings again.
 */
public class OptimisationSettings
{

    boolean interpolateLit;
    boolean interpolateBlanked;
    float   maxDistLit   = 0.01f;
    float   maxDistBlank = 0.01f;
    boolean angleDwell       = true;
    float   angleDwellFactor = 1;
    boolean blankDwell       = true;
    int     blankDwellAmount = 11;
    int     litDwellAmount    = 0;
    int     colourShift       = 0;
    boolean orderParts;
    // Off by default, so existing projects keep their output
    int     cornerDwellAmount = 0;
    float   cornerDwellAngle  = 30;
    boolean clippingEnabled;
    // Off by default: it never did anything before, so this keeps the output of existing projects the same
    boolean reduceData        = false;
    float   reduceDataAngle   = 1;
    float[] clipBounds       = new float[]{-1f, 1f, 1f, -1f};

    public OptimisationSettings()
    {
        interpolateLit = true;
        interpolateBlanked = true;
        clippingEnabled = true;
    }

    /**
     * @deprecated never did anything; corner dwell is {@link #getCornerDwellAmount()}
     */
    @Deprecated
    public float getAngleDwellFactor()
    {
        return angleDwellFactor;
    }

    /**
     * @deprecated never did anything; corner dwell is {@link #setCornerDwellAmount(int)}
     */
    @Deprecated
    public OptimisationSettings setAngleDwellFactor(float angleDwellFactor)
    {
        this.angleDwellFactor = angleDwellFactor;
        return this;
    }

    public boolean isBlankDwell()
    {
        return blankDwell;
    }

    public OptimisationSettings setBlankDwell(boolean blankDwell)
    {
        this.blankDwell = blankDwell;
        return this;
    }

    public int getBlankDwellAmount()
    {
        return blankDwellAmount;
    }

    public OptimisationSettings setBlankDwellAmount(int blankDwellAmount)
    {
        this.blankDwellAmount = blankDwellAmount;
        return this;
    }

    /**
     * How many lit copies of the last point of a lit part are added before the beam turns off, so the scanners reach
     * the end of the line (and shapes close) before the laser goes off. Independent of {@link #isBlankDwell()}.
     */
    public int getLitDwellAmount()
    {
        return litDwellAmount;
    }

    public OptimisationSettings setLitDwellAmount(int litDwellAmount)
    {
        this.litDwellAmount = litDwellAmount;
        return this;
    }

    /**
     * By how many points the colours (including blanking) are delayed relative to the positions, to make up for the
     * scanners lagging behind the laser, which switches almost instantly: a point's colour is only shown once the
     * scanners have caught up with it. Negative brings the colours forward, for slow modulation. Applied last, after
     * the dwell points.
     */
    public int getColourShift()
    {
        return colourShift;
    }

    public OptimisationSettings setColourShift(int colourShift)
    {
        this.colourShift = colourShift;
        return this;
    }

    /**
     * Whether the lit parts of a frame are put in the order (and direction) with the shortest blanked jumps between
     * them. Happens before interpolation.
     */
    /**
     * The most lit points added at a corner, for a line that turns right back; gentler corners get fewer. 0 switches
     * corner dwell off. See {@link #getCornerDwellAngle()}.
     */
    public int getCornerDwellAmount()
    {
        return cornerDwellAmount;
    }

    public OptimisationSettings setCornerDwellAmount(int cornerDwellAmount)
    {
        this.cornerDwellAmount = cornerDwellAmount;
        return this;
    }

    /**
     * The turn, in degrees, a point needs to make to count as a corner. Below it, it's part of a curve (or a line)
     * and gets no corner dwell.
     */
    public float getCornerDwellAngle()
    {
        return cornerDwellAngle;
    }

    public OptimisationSettings setCornerDwellAngle(float cornerDwellAngle)
    {
        this.cornerDwellAngle = cornerDwellAngle;
        return this;
    }

    public boolean isOrderParts()
    {
        return orderParts;
    }

    public OptimisationSettings setOrderParts(boolean orderParts)
    {
        this.orderParts = orderParts;
        return this;
    }

    public float[] getClipBounds()
    {
        return clipBounds;
    }

    /**
     * Set the boundaries of the rectangle outside of which points should be clipped away
     *
     * @param clipBounds float array containing coordinates in the range -1..1, in this order: left, up, right, down
     *                   (clockwise)
     * @return this
     */
    public OptimisationSettings setClipBounds(float[] clipBounds)
    {
        this.clipBounds = clipBounds;
        return this;
    }

    public boolean isInterpolateLit()
    {
        return interpolateLit;
    }

    public OptimisationSettings setInterpolateLit(boolean interpolateLit)
    {
        this.interpolateLit = interpolateLit;
        return this;
    }

    public boolean isInterpolateBlanked()
    {
        return interpolateBlanked;
    }

    public OptimisationSettings setInterpolateBlanked(boolean interpolateBlanked)
    {
        this.interpolateBlanked = interpolateBlanked;
        return this;
    }

    public float getMaxDistLit()
    {
        return maxDistLit;
    }

    public OptimisationSettings setMaxDistLit(float maxDistLit)
    {
        this.maxDistLit = maxDistLit;
        return this;
    }

    public float getMaxDistBlank()
    {
        return maxDistBlank;
    }

    public OptimisationSettings setMaxDistBlank(float maxDistBlank)
    {
        this.maxDistBlank = maxDistBlank;
        return this;
    }

    /**
     * @deprecated never did anything; corner dwell is {@link #getCornerDwellAmount()}
     */
    @Deprecated
    public boolean isAngleDwell()
    {
        return angleDwell;
    }

    /**
     * @deprecated never did anything; corner dwell is {@link #setCornerDwellAmount(int)}
     */
    @Deprecated
    public OptimisationSettings setAngleDwell(boolean angleDwell)
    {
        this.angleDwell = angleDwell;
        return this;
    }

    public boolean isClippingEnabled()
    {
        return clippingEnabled;
    }

    public OptimisationSettings setClippingEnabled(boolean clippingEnabled)
    {
        this.clippingEnabled = clippingEnabled;
        return this;
    }

    /**
     * The largest change of direction, in degrees, at a point that {@link #isReduceData() data reduction} may still
     * remove. 0 only removes points that are exactly on a straight line.
     */
    public float getReduceDataAngle()
    {
        return reduceDataAngle;
    }

    public OptimisationSettings setReduceDataAngle(float reduceDataAngle)
    {
        this.reduceDataAngle = reduceDataAngle;
        return this;
    }

    /**
     * Whether points in the middle of a straight line (within {@link #getReduceDataAngle()}) in the same colour are
     * removed. This happens before interpolation, which then spreads points evenly along the line again: without
     * interpolation, lines get fewer points and are drawn faster, so they get dimmer.
     */
    public boolean isReduceData()
    {
        return reduceData;
    }

    public OptimisationSettings setReduceData(boolean reduceData)
    {
        this.reduceData = reduceData;
        return this;
    }


    public String toJSON()
    {
        JSONObject output = new JSONObject();
        output.setFloat("maxDistBlank", maxDistBlank);
        output.setFloat("maxDistLit", maxDistLit);
        output.setBoolean("isAngleDwell", angleDwell);
        output.setBoolean("blankDwell", blankDwell);
        output.setBoolean("isInterpolateBlanked", interpolateBlanked);
        output.setBoolean("isInterpolateLit", interpolateLit);
        output.setInt("blankDwellAmount", blankDwellAmount);
        output.setInt("litDwellAmount", litDwellAmount);
        output.setInt("colourShift", colourShift);
        output.setBoolean("orderParts", orderParts);
        output.setInt("cornerDwellAmount", cornerDwellAmount);
        output.setFloat("cornerDwellAngle", cornerDwellAngle);
        output.setFloat("angleDwellFactor", angleDwellFactor);
        output.setBoolean("reduceData", reduceData);
        output.setFloat("reduceDataAngle", reduceDataAngle);
        output.setBoolean("clippingEnabled", clippingEnabled);
        output.setJSONArray("clipBounds", new JSONArray(new FloatList(clipBounds)));

        return output.toString();
    }

    public void fromJSON(String json)
    {
        JSONObject input = JSONObject.parse(json);
        maxDistBlank = input.getFloat("maxDistBlank", maxDistBlank);
        maxDistLit = input.getFloat("maxDistLit", maxDistLit);
        angleDwell = input.getBoolean("isAngleDwell", angleDwell);
        blankDwell = input.getBoolean("blankDwell", blankDwell);
        interpolateBlanked = input.getBoolean("isInterpolateBlanked", interpolateBlanked);
        interpolateLit = input.getBoolean("isInterpolateLit", interpolateLit);
        blankDwellAmount = input.getInt("blankDwellAmount", blankDwellAmount);
        litDwellAmount = input.getInt("litDwellAmount", litDwellAmount);
        colourShift = input.getInt("colourShift", colourShift);
        orderParts = input.getBoolean("orderParts", orderParts);
        cornerDwellAmount = input.getInt("cornerDwellAmount", cornerDwellAmount);
        cornerDwellAngle = input.getFloat("cornerDwellAngle", cornerDwellAngle);
        angleDwellFactor = input.getFloat("angleDwellFactor", angleDwellFactor);
        reduceData = input.getBoolean("reduceData", reduceData);
        reduceDataAngle = input.getFloat("reduceDataAngle", reduceDataAngle);
        clippingEnabled = input.getBoolean("clippingEnabled", clippingEnabled);
        JSONArray bounds = input.getJSONArray("clipBounds");
        if (bounds != null && bounds.size() == 4)
        {
            clipBounds = bounds.getFloatArray();
        }
    }


}

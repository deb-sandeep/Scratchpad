package com.sandy.scratchpad.colorstudio.colorwheel;

import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;

import java.awt.image.BufferedImage ;
import java.util.ArrayList ;
import java.util.Comparator ;
import java.util.List ;
import java.util.function.BooleanSupplier ;

/**
 * A continuous colour field across the wheel: hue from theta, chroma
 * proportional to r, neutral grey at the centre. Every pixel is OKLCH at
 * the fixed lightness {@link WheelColorModel#FIXED_L}, so only hue and
 * saturation vary.
 *
 * Two ways to choose the colour along the rim:
 * <ul>
 *   <li>{@link Mode#HUE_ANCHORS} - the wheel's own hue mapping; the ideal
 *       wheel, same as {@link WheelColorModel#paletteColor}.</li>
 *   <li>{@link Mode#SUPPLY_PAINTS} - blends between the user's saturated
 *       paints (r &gt;= {@link #SUPPLY_MIN_R}) at their own theta. Blending
 *       is in OKLab, so between two paints far apart in hue the rim goes
 *       muddy: that gap shows which hues the supply cannot reach.</li>
 * </ul>
 *
 * Pure computation; safe to call off the event thread.
 */
public final class WheelFill {

    public enum Mode { HUE_ANCHORS, SUPPLY_PAINTS }

    /** Supply paints at least this saturated anchor the SUPPLY_PAINTS ramp. */
    public static final double SUPPLY_MIN_R = 0.7 ;

    /** Rim colour lookup resolution: entries per degree. */
    private static final int STEPS_PER_DEG = 4 ;

    private WheelFill() {}

    /**
     * Renders the fill for a drawing area of the given size. Pixels outside
     * the wheel are transparent.
     *
     * @param cancelled checked once per row; when it turns true rendering stops
     * @return the image, or null if cancelled
     */
    public static BufferedImage render( WheelGeometry geo, int width, int height,
                                        Mode mode, List<PaletteColor> supply,
                                        BooleanSupplier cancelled ) {

        double[][] rim = ( mode == Mode.SUPPLY_PAINTS ) ? supplyRim( supply ) : anchorRim() ;
        int steps = rim.length ;

        BufferedImage img = new BufferedImage( Math.max( 1, width ), Math.max( 1, height ),
                                               BufferedImage.TYPE_INT_ARGB ) ;
        double cx = geo.getCenterX(), cy = geo.getCenterY(), R = geo.getWheelRadiusPx() ;
        int y0 = (int)Math.max( 0, Math.floor( cy - R ) ), y1 = (int)Math.min( height - 1, Math.ceil( cy + R ) ) ;
        int x0 = (int)Math.max( 0, Math.floor( cx - R ) ), x1 = (int)Math.min( width  - 1, Math.ceil( cx + R ) ) ;

        for( int y = y0; y <= y1; y++ ) {
            if( cancelled.getAsBoolean() ) return null ;
            for( int x = x0; x <= x1; x++ ) {
                double px = x + 0.5, py = y + 0.5 ;
                double r  = Math.hypot( px - cx, py - cy ) / R ;
                if( r > 1 ) continue ;
                double theta = geo.toWheel( px, py ).getAngle() ;
                int    i     = (int)Math.round( ( theta + 180 ) * STEPS_PER_DEG ) % steps ;
                double a = rim[i][0] * r ;
                double b = rim[i][1] * r ;
                RgbColor c = WheelColorModel.oklchToRgb( WheelColorModel.FIXED_L, Math.hypot( a, b ),
                                                         Math.toDegrees( Math.atan2( b, a ) ) ) ;
                img.setRGB( x, y, 0xFF000000 | c.getRed() << 16 | c.getGreen() << 8 | c.getBlue() ) ;
            }
        }
        return img ;
    }

    // ---------------- Rim colour ramps ----------------
    // Each ramp is an OKLab (a, b) per theta step, starting at theta = -180.

    private static double[][] anchorRim() {
        double[][] rim = new double[ 360 * STEPS_PER_DEG ][] ;
        for( int i = 0; i < rim.length; i++ ) {
            rim[i] = ab( WheelColorModel.C_MAX, thetaOf( i ) ) ;
        }
        return rim ;
    }

    private static double[][] supplyRim( List<PaletteColor> supply ) {
        List<double[]> stops = new ArrayList<>() ;   // { theta, a, b }
        for( PaletteColor p : supply ) {
            if( p.getR() >= SUPPLY_MIN_R ) {
                double[] ab = ab( p.getR() * WheelColorModel.C_MAX, p.getTheta() ) ;
                stops.add( new double[]{ p.getTheta(), ab[0], ab[1] } ) ;
            }
        }
        stops.sort( Comparator.comparingDouble( s -> s[0] ) ) ;

        double[][] rim = new double[ 360 * STEPS_PER_DEG ][] ;
        for( int i = 0; i < rim.length; i++ ) {
            rim[i] = blendStops( stops, thetaOf( i ) ) ;
        }
        return rim ;
    }

    /** Linear OKLab blend between the two stops either side of theta, wrapping at ±180. */
    private static double[] blendStops( List<double[]> stops, double theta ) {
        if( stops.isEmpty() ) return new double[]{ 0, 0 } ;
        if( stops.size() == 1 ) return new double[]{ stops.get( 0 )[1], stops.get( 0 )[2] } ;

        double[] before = stops.get( stops.size() - 1 ) ;   // wraps
        double[] after  = stops.get( 0 ) ;
        for( double[] s : stops ) {
            if( s[0] <= theta ) before = s ;
        }
        for( int k = stops.size() - 1; k >= 0; k-- ) {
            if( stops.get( k )[0] >= theta ) after = stops.get( k ) ;
        }
        double span = positiveMod( after[0] - before[0] ) ;
        double t    = span == 0 ? 0 : positiveMod( theta - before[0] ) / span ;
        return new double[]{ before[1] + t * ( after[1] - before[1] ),
                             before[2] + t * ( after[2] - before[2] ) } ;
    }

    private static double[] ab( double chroma, double theta ) {
        double h = Math.toRadians( WheelColorModel.rybThetaToOklchHue( theta ) ) ;
        return new double[]{ chroma * Math.cos( h ), chroma * Math.sin( h ) } ;
    }

    private static double thetaOf( int step ) {
        return -180 + (double)step / STEPS_PER_DEG ;
    }

    private static double positiveMod( double deg ) {
        double m = deg % 360 ;
        return m < 0 ? m + 360 : m ;
    }
}

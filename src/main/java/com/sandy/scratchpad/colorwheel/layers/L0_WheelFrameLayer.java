package com.sandy.scratchpad.colorwheel.layers;

import java.awt.BasicStroke ;
import java.awt.Color ;
import java.awt.Font ;
import java.awt.FontMetrics ;
import java.awt.Graphics2D ;
import java.awt.Shape ;
import java.awt.Stroke ;
import java.awt.font.TextLayout ;
import java.awt.geom.AffineTransform ;
import java.awt.geom.Ellipse2D ;
import java.awt.geom.Line2D ;
import java.awt.geom.Point2D ;

import com.sandy.scratchpad.colorwheel.WheelColorModel ;
import com.sandy.scratchpad.colorwheel.WheelGeometry ;
import com.sandy.scratchpad.colorwheel.WheelPoint ;

/**
 * Layer 0 - the line diagram of the wheel. Painted bottom-up:
 *
 *   1. Background fill
 *   2. Minor angle guides  - small dotted lines at 10, 20, 40, 50, ... degrees
 *   3. Radius rings        - every 0.25
 *   4. Major angle guides  - solid lines every 30 degrees
 *   5. Secondary axes      - dotted lines for violet, orange, green, in their color
 *   6. Primary axes        - solid lines for blue, red, yellow, in their color
 *   7. Outer rim           - radius 1.0
 *   8. Angle values        - every 10 degrees just outside the rim; 30, 60, 90 ...
 *                            prominent, 10, 20, 40, 50 ... smaller and lighter
 *   9. Color names         - outside the angle values, in their own colors
 *
 * Guide lines and the rim are shades of grey; only the color axes and the
 * color names carry color.
 */
public class L0_WheelFrameLayer implements Layer {

    // ---------------- Greys, lightest to darkest ----------------
    private static final Color BG_COLOR         = Color.WHITE ;
    private static final Color MINOR_GUIDE_GREY = new Color( 200, 200, 200 ) ;
    private static final Color RING_GREY        = new Color( 215, 215, 215 ) ;
    private static final Color MAJOR_GUIDE_GREY = new Color( 190, 190, 190 ) ;
    private static final Color RIM_GREY         = new Color(  60,  60,  60 ) ;
    private static final Color ANGLE_TEXT_GREY  = new Color( 100, 100, 100 ) ;
    private static final Color MINOR_ANGLE_GREY = new Color( 160, 160, 160 ) ;
    private static final Color NAME_OUTLINE     = new Color(  80,  80,  80 ) ;

    // ---------------- Strokes ----------------
    private static final Stroke MINOR_GUIDE_STROKE =
            new BasicStroke( 1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                             10f, new float[]{ 0.1f, 7f }, 0f ) ;
    private static final Stroke RING_STROKE        = new BasicStroke( 1f ) ;
    private static final Stroke MAJOR_GUIDE_STROKE = new BasicStroke( 1f ) ;
    private static final Stroke SECONDARY_STROKE   =
            new BasicStroke( 3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                             10f, new float[]{ 0.1f, 10f }, 0f ) ;
    private static final Stroke PRIMARY_STROKE     = new BasicStroke( 2f ) ;
    private static final Stroke RIM_STROKE         = new BasicStroke( 3f ) ;

    private static final double RING_STEP       = 0.25 ; // radius units
    private static final int    MINOR_STEP_DEG  = 10 ;
    private static final int    MAJOR_STEP_DEG  = 30 ;

    // Font sizes as a fraction of the image size
    private static final double ANGLE_FONT_FRAC = 0.013 ;
    private static final double MINOR_ANGLE_FONT_FRAC = 0.009 ;
    private static final double NAME_FONT_FRAC  = 0.020 ;

    // Gap (px) between rim and angle labels, and between angle and name labels
    private static final double LABEL_GAP_PX    = 10 ;

    /** OKLCH lightness for the color name labels - mid, so they read on white. */
    private static final double NAME_LABEL_L = 0.55 ;

    /**
     * A named color shown on the frame: where it sits and what it looks like.
     * The label color comes from the same OKLCH model as the swatches, at
     * full saturation (r = 1) and NAME_LABEL_L lightness.
     */
    private static class FrameColor {
        final String     name ;
        final WheelPoint point ;
        final Color      color ;

        FrameColor( String name, WheelPoint point ) {
            this.name  = name ;
            this.point = point ;
            this.color = WheelColorModel.paletteAppearance( 1.0, point.getAngle(),
                                                            NAME_LABEL_L ).toAwtColor() ;
        }
    }

    private static final FrameColor[] PRIMARIES = {
        new FrameColor( "Blue",   WheelPoint.BLUE   ),
        new FrameColor( "Red",    WheelPoint.RED    ),
        new FrameColor( "Yellow", WheelPoint.YELLOW ),
    } ;

    private static final FrameColor[] SECONDARIES = {
        new FrameColor( "Violet", WheelPoint.VIOLET ),
        new FrameColor( "Orange", WheelPoint.ORANGE ),
        new FrameColor( "Green",  WheelPoint.GREEN  ),
    } ;

    @Override
    public String getName() {
        return "Wheel frame" ;
    }

    @Override
    public void render( Graphics2D g, WheelGeometry geo ) {
        paintBackground   ( g, geo ) ;
        paintMinorGuides  ( g, geo ) ;
        paintRadiusRings  ( g, geo ) ;
        paintMajorGuides  ( g, geo ) ;
        paintAxes         ( g, geo, SECONDARIES, SECONDARY_STROKE ) ;
        paintAxes         ( g, geo, PRIMARIES,   PRIMARY_STROKE   ) ;
        paintRim          ( g, geo ) ;
        paintAngleLabels  ( g, geo ) ;
        paintColorNames   ( g, geo, PRIMARIES   ) ;
        paintColorNames   ( g, geo, SECONDARIES ) ;
    }

    // ---------------- Lines ----------------

    private void paintBackground( Graphics2D g, WheelGeometry geo ) {
        g.setColor( BG_COLOR ) ;
        g.fillRect( 0, 0, geo.getImageSize(), geo.getImageSize() ) ;
    }

    /** Small dotted lines at every 10 degrees that isn't a multiple of 30. */
    private void paintMinorGuides( Graphics2D g, WheelGeometry geo ) {
        g.setColor( MINOR_GUIDE_GREY ) ;
        g.setStroke( MINOR_GUIDE_STROKE ) ;
        for( int a = -180; a < 180; a += MINOR_STEP_DEG ) {
            if( a % MAJOR_STEP_DEG != 0 ) {
                drawRadial( g, geo, a ) ;
            }
        }
    }

    private void paintRadiusRings( Graphics2D g, WheelGeometry geo ) {
        g.setColor( RING_GREY ) ;
        g.setStroke( RING_STROKE ) ;
        for( double r = RING_STEP; r < 1.0; r += RING_STEP ) {
            drawCircle( g, geo, r ) ;
        }
    }

    /** Solid light lines every 30 degrees (color axes are drawn over these). */
    private void paintMajorGuides( Graphics2D g, WheelGeometry geo ) {
        g.setColor( MAJOR_GUIDE_GREY ) ;
        g.setStroke( MAJOR_GUIDE_STROKE ) ;
        for( int a = -180; a < 180; a += MAJOR_STEP_DEG ) {
            drawRadial( g, geo, a ) ;
        }
    }

    /** Each axis is drawn in its own color (the same color as its name label). */
    private void paintAxes( Graphics2D g, WheelGeometry geo,
                            FrameColor[] colors, Stroke stroke ) {
        g.setStroke( stroke ) ;
        for( FrameColor fc : colors ) {
            g.setColor( fc.color ) ;
            drawRadial( g, geo, fc.point.getAngle() ) ;
        }
    }

    private void paintRim( Graphics2D g, WheelGeometry geo ) {
        g.setColor( RIM_GREY ) ;
        g.setStroke( RIM_STROKE ) ;
        drawCircle( g, geo, 1.0 ) ;
    }

    // ---------------- Labels ----------------

    /**
     * Angle values every 10 degrees, with sign per the wheel convention
     * (+ve anticlockwise). Multiples of 30 are prominent; the rest are
     * smaller and lighter.
     */
    private void paintAngleLabels( Graphics2D g, WheelGeometry geo ) {
        Font majorFont = angleFont( geo ) ;
        Font minorFont = new Font( Font.SANS_SERIF, Font.PLAIN,
                                   (int)( geo.getImageSize() * MINOR_ANGLE_FONT_FRAC ) ) ;

        for( int a = -170; a <= 180; a += MINOR_STEP_DEG ) {
            boolean major = ( a % MAJOR_STEP_DEG == 0 ) ;
            g.setColor( major ? ANGLE_TEXT_GREY : MINOR_ANGLE_GREY ) ;
            g.setFont ( major ? majorFont       : minorFont        ) ;
            drawLabelOutsideRim( g, geo, a, angleText( a ), LABEL_GAP_PX ) ;
        }
    }

    /** Color names sit just outside the angle label at the same angle. */
    private void paintColorNames( Graphics2D g, WheelGeometry geo,
                                  FrameColor[] colors ) {
        FontMetrics angleFm = g.getFontMetrics( angleFont( geo ) ) ;
        Font nameFont = new Font( Font.SANS_SERIF, Font.BOLD,
                                  (int)( geo.getImageSize() * NAME_FONT_FRAC ) ) ;
        g.setFont( nameFont ) ;

        for( FrameColor fc : colors ) {
            double angle = fc.point.getAngle() ;

            // Skip past the full extent of the angle label along this direction
            double angleLabelDepth = 2 * extentAlong( angleFm, angleText( angle ), angle ) ;
            double gapPx = LABEL_GAP_PX + angleLabelDepth + LABEL_GAP_PX ;

            Point2D.Double c = labelCenter( g.getFontMetrics(), geo, angle, fc.name, gapPx ) ;
            drawOutlinedText( g, fc.name, c, fc.color ) ;
        }
    }

    // ---------------- Helpers ----------------

    private Font angleFont( WheelGeometry geo ) {
        return new Font( Font.SANS_SERIF, Font.PLAIN,
                         (int)( geo.getImageSize() * ANGLE_FONT_FRAC ) ) ;
    }

    private static String angleText( double angle ) {
        return String.format( "%d°", (int)Math.round( angle ) ) ;
    }

    private void drawCircle( Graphics2D g, WheelGeometry geo, double radius ) {
        double rPx = radius * geo.getWheelRadiusPx() ;
        g.draw( new Ellipse2D.Double( geo.getCenterX() - rPx,
                                      geo.getCenterY() - rPx,
                                      2 * rPx, 2 * rPx ) ) ;
    }

    private void drawRadial( Graphics2D g, WheelGeometry geo, double angleDeg ) {
        g.draw( new Line2D.Double( geo.getCenter(),
                                   geo.toPixel( angleDeg, 1.0 ) ) ) ;
    }

    /**
     * Half the depth of a text's bounding box measured along the radial
     * direction at the given angle. Placing the box center this far out
     * from a circle makes the box just touch it.
     */
    private static double extentAlong( FontMetrics fm, String text, double angleDeg ) {
        double theta = Math.toRadians( angleDeg ) ;
        return Math.abs( Math.sin( theta ) ) * fm.stringWidth( text ) / 2.0 +
               Math.abs( Math.cos( theta ) ) * fm.getAscent() / 2.0 ;
    }

    /** Center point for a label whose box sits gapPx outside the rim. */
    private static Point2D.Double labelCenter( FontMetrics fm, WheelGeometry geo,
                                               double angleDeg, String text,
                                               double gapPx ) {
        double outPx  = gapPx + extentAlong( fm, text, angleDeg ) ;
        double radius = 1.0 + outPx / geo.getWheelRadiusPx() ;
        return geo.toPixel( angleDeg, radius ) ;
    }

    private void drawLabelOutsideRim( Graphics2D g, WheelGeometry geo,
                                      double angleDeg, String text, double gapPx ) {
        FontMetrics fm = g.getFontMetrics() ;
        Point2D.Double c = labelCenter( fm, geo, angleDeg, text, gapPx ) ;
        g.drawString( text,
                      (float)( c.x - fm.stringWidth( text ) / 2.0 ),
                      (float)( c.y + fm.getAscent() / 2.0 ) ) ;
    }

    /**
     * Fills the text with its color and strokes a thin grey outline, so light
     * colors like yellow stay readable on the white background.
     */
    private void drawOutlinedText( Graphics2D g, String text,
                                   Point2D.Double center, Color fill ) {
        FontMetrics fm = g.getFontMetrics() ;
        TextLayout  tl = new TextLayout( text, g.getFont(), g.getFontRenderContext() ) ;
        double x = center.x - fm.stringWidth( text ) / 2.0 ;
        double y = center.y + fm.getAscent() / 2.0 ;
        Shape outline = tl.getOutline( AffineTransform.getTranslateInstance( x, y ) ) ;

        g.setColor( fill ) ;
        g.fill( outline ) ;
        g.setColor( NAME_OUTLINE ) ;
        g.setStroke( new BasicStroke( 1.2f ) ) ;
        g.draw( outline ) ;
    }
}

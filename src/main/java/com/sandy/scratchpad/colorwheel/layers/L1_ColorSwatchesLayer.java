package com.sandy.scratchpad.colorwheel.layers;

import java.awt.BasicStroke ;
import java.awt.Color ;
import java.awt.Font ;
import java.awt.FontMetrics ;
import java.awt.Graphics2D ;
import java.awt.Shape ;
import java.awt.font.TextLayout ;
import java.awt.geom.AffineTransform ;
import java.awt.geom.Ellipse2D ;
import java.awt.geom.Point2D ;
import java.awt.geom.Rectangle2D ;
import java.util.ArrayList ;
import java.util.Comparator ;
import java.util.List ;

import com.sandy.scratchpad.colorwheel.WheelColorModel ;
import com.sandy.scratchpad.colorwheel.WheelGeometry ;
import com.sandy.scratchpad.colorwheel.palette.PaletteColor ;

/**
 * Layer 1 - one circular swatch per palette color, placed at its
 * (theta, r) wheel coordinate and labelled with its name.
 *
 * Swatch fill comes from {@link WheelColorModel#paletteAppearance} with the
 * paint's (r, theta), but its lightness is lifted for display, more so the
 * closer the color is to the center:
 *
 *     displayL = L + (1 - L) * INNER_LIFT * (1 - r)
 *
 * Low-r colors are both desaturated and often dark (umbers, Payne's grey),
 * so at their true L they all render as near-black. The lift keeps them
 * distinguishable while rim colors stay almost true. This is display-only:
 * {@link PaletteColor#getRgb()} / getHsl() still return the true appearance.
 *
 * Painted in two passes - all swatches, then all labels - so that a label
 * is never hidden under a neighbouring swatch. Labels are placed greedily:
 * for each swatch, candidate spots around it are tried (spots facing away
 * from the wheel center first) and the first one that doesn't overlap
 * another swatch, an already placed label or the image edge is used.
 */
public class L1_ColorSwatchesLayer implements Layer {

    private static final double SWATCH_RADIUS_FRAC = 0.032 ; // of wheel radius
    private static final double INNER_LIFT         = 0.5 ;   // 0 = true L; see class doc
    private static final double LABEL_FONT_FRAC    = 0.011 ; // of image size
    private static final double LABEL_GAP_PX       = 4 ;
    private static final double RIM_PAD_PX         = 6 ;   // keep labels this far inside the rim

    // Very muted edge: mostly transparent, so it reads as a faint shade of the
    // swatch itself, but still separates pale swatches from the white background.
    private static final Color  SWATCH_OUTLINE = new Color(   0,   0,   0,  35 ) ;
    private static final Color  LABEL_COLOR    = new Color(  40,  40,  40 ) ;
    private static final Color  LABEL_HALO     = new Color( 255, 255, 255, 220 ) ;

    private final List<PaletteColor> colors ;

    public L1_ColorSwatchesLayer( List<PaletteColor> colors ) {
        this.colors = new ArrayList<>( colors ) ;
    }

    @Override
    public String getName() {
        return "Color swatches (" + colors.size() + ")" ;
    }

    @Override
    public void render( Graphics2D g, WheelGeometry geo ) {
        double swatchR = geo.getWheelRadiusPx() * SWATCH_RADIUS_FRAC ;

        List<Rectangle2D> occupied = new ArrayList<>() ;
        for( PaletteColor c : colors ) {
            Point2D.Double p = geo.toPixel( c.toWheelPoint() ) ;
            paintSwatch( g, p, swatchR, displayColor( c ) ) ;
            occupied.add( circleBounds( p, swatchR ) ) ;
        }

        g.setFont( new Font( Font.SANS_SERIF, Font.PLAIN,
                             (int)( geo.getImageSize() * LABEL_FONT_FRAC ) ) ) ;
        for( PaletteColor c : colors ) {
            Point2D.Double p = geo.toPixel( c.toWheelPoint() ) ;
            Rectangle2D box  = placeLabel( g.getFontMetrics(), c.getName(),
                                           p, swatchR, geo, occupied ) ;
            occupied.add( box ) ;
            paintLabel( g, c.getName(), box ) ;
        }
    }

    // ---------------- Painting ----------------

    /** The swatch fill: true appearance with lightness lifted towards the center. */
    private static Color displayColor( PaletteColor c ) {
        double L        = c.getLightness() ;
        double displayL = L + ( 1 - L ) * INNER_LIFT * ( 1 - c.getR() ) ;
        return WheelColorModel.paletteAppearance( c.getR(), c.getTheta(), displayL )
                              .toAwtColor() ;
    }

    private void paintSwatch( Graphics2D g, Point2D.Double p, double r, Color fill ) {
        Ellipse2D circle = new Ellipse2D.Double( p.x - r, p.y - r, 2 * r, 2 * r ) ;
        g.setColor( fill ) ;
        g.fill( circle ) ;
        g.setColor( SWATCH_OUTLINE ) ;
        g.setStroke( new BasicStroke( 1f ) ) ;
        g.draw( circle ) ;
    }

    /** Text with a soft white halo so it reads over grid lines. */
    private void paintLabel( Graphics2D g, String text, Rectangle2D box ) {
        FontMetrics fm = g.getFontMetrics() ;
        TextLayout  tl = new TextLayout( text, g.getFont(), g.getFontRenderContext() ) ;
        Shape outline  = tl.getOutline( AffineTransform.getTranslateInstance(
                                        box.getX(), box.getY() + fm.getAscent() ) ) ;

        g.setColor( LABEL_HALO ) ;
        g.setStroke( new BasicStroke( 4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND ) ) ;
        g.draw( outline ) ;
        g.setColor( LABEL_COLOR ) ;
        g.fill( outline ) ;
    }

    // ---------------- Label placement ----------------

    /**
     * Picks a label box next to the swatch at p. Candidates are the eight
     * compass positions around the swatch, tried in order of how much they
     * point away from the wheel center.
     *
     * A label must stay inside the rim - the ring outside it belongs to
     * Layer 0's angle and color-name labels. If every inside spot collides
     * with something, the first inside spot is used anyway; if none is
     * inside at all, the most outward spot is used.
     */
    private Rectangle2D placeLabel( FontMetrics fm, String text, Point2D.Double p,
                                    double swatchR, WheelGeometry geo,
                                    List<Rectangle2D> occupied ) {

        double w = fm.stringWidth( text ) ;
        double h = fm.getAscent() + fm.getDescent() ;
        double d = swatchR + LABEL_GAP_PX ;

        // Outward unit vector (from wheel center through the swatch)
        double ox = p.x - geo.getCenterX() ;
        double oy = p.y - geo.getCenterY() ;
        double len = Math.hypot( ox, oy ) ;
        if( len < 1e-6 ) { ox = 1 ; oy = 0 ; } else { ox /= len ; oy /= len ; }
        final double outX = ox, outY = oy ;

        // (dx, dy) = compass direction; box is anchored so it sits beyond
        // the swatch in that direction.
        List<double[]> dirs = new ArrayList<>() ;
        double k = Math.sqrt( 0.5 ) ;
        dirs.add( new double[]{  1,  0 } ) ;
        dirs.add( new double[]{ -1,  0 } ) ;
        dirs.add( new double[]{  0, -1 } ) ;
        dirs.add( new double[]{  0,  1 } ) ;
        dirs.add( new double[]{  k, -k } ) ;
        dirs.add( new double[]{  k,  k } ) ;
        dirs.add( new double[]{ -k, -k } ) ;
        dirs.add( new double[]{ -k,  k } ) ;
        dirs.sort( Comparator.comparingDouble( ( double[] v ) -> -( v[0]*outX + v[1]*outY ) ) ) ;

        Rectangle2D first       = null ;
        Rectangle2D firstInside = null ;
        for( double[] v : dirs ) {
            Rectangle2D box = boxInDirection( p, d, w, h, v[0], v[1] ) ;
            if( first == null ) first = box ;
            if( !insideWheel( box, geo ) ) continue ;
            if( firstInside == null ) firstInside = box ;
            if( !overlapsAny( box, occupied ) ) {
                return box ;
            }
        }
        return firstInside != null ? firstInside : first ;
    }

    /**
     * Box of size w x h whose nearest edge/corner is distance d from p in
     * direction (dx, dy). Horizontal directions center the box vertically,
     * vertical ones center it horizontally.
     */
    private static Rectangle2D boxInDirection( Point2D.Double p, double d,
                                               double w, double h,
                                               double dx, double dy ) {
        double ax = p.x + dx * d ;
        double ay = p.y + dy * d ;

        double x = ( dx > 0.1 ) ? ax : ( dx < -0.1 ) ? ax - w : ax - w / 2 ;
        double y = ( dy > 0.1 ) ? ay : ( dy < -0.1 ) ? ay - h : ay - h / 2 ;
        return new Rectangle2D.Double( x, y, w, h ) ;
    }

    /** True if all four corners of the box lie inside the rim (with a small pad). */
    private static boolean insideWheel( Rectangle2D box, WheelGeometry geo ) {
        double limit = geo.getWheelRadiusPx() - RIM_PAD_PX ;
        double[][] corners = {
            { box.getMinX(), box.getMinY() }, { box.getMaxX(), box.getMinY() },
            { box.getMinX(), box.getMaxY() }, { box.getMaxX(), box.getMaxY() },
        } ;
        for( double[] c : corners ) {
            if( Math.hypot( c[0] - geo.getCenterX(), c[1] - geo.getCenterY() ) > limit ) {
                return false ;
            }
        }
        return true ;
    }

    private static boolean overlapsAny( Rectangle2D box, List<Rectangle2D> occupied ) {
        for( Rectangle2D o : occupied ) {
            if( box.intersects( o ) ) return true ;
        }
        return false ;
    }

    private static Rectangle2D circleBounds( Point2D.Double p, double r ) {
        return new Rectangle2D.Double( p.x - r, p.y - r, 2 * r, 2 * r ) ;
    }
}

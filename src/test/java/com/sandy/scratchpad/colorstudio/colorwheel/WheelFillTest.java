package com.sandy.scratchpad.colorstudio.colorwheel;

import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteConfigReader ;
import org.junit.Test ;

import java.awt.geom.Point2D ;
import java.awt.image.BufferedImage ;
import java.util.List ;

import static org.junit.Assert.* ;

public class WheelFillTest {

    private static final int SIZE = 201 ;
    private final WheelGeometry geo = new WheelGeometry( SIZE, 1 ) ;

    @Test
    public void anchorsFillIsGreyAtCentreAndTransparentOutside() {
        BufferedImage img = WheelFill.render( geo, SIZE, SIZE, WheelFill.Mode.HUE_ANCHORS, List.of(), () -> false ) ;
        int centre = img.getRGB( SIZE / 2, SIZE / 2 ) ;
        int r = ( centre >> 16 ) & 0xFF, g = ( centre >> 8 ) & 0xFF, b = centre & 0xFF ;
        assertTrue( "near-neutral centre", Math.max( r, Math.max( g, b ) ) - Math.min( r, Math.min( g, b ) ) <= 4 ) ;
        assertEquals( "corner transparent", 0, img.getRGB( 0, 0 ) >>> 24 ) ;
    }

    @Test
    public void anchorsRimMatchesEqualLightnessColour() {
        BufferedImage img = WheelFill.render( geo, SIZE, SIZE, WheelFill.Mode.HUE_ANCHORS, List.of(), () -> false ) ;
        Point2D.Double p = geo.toPixel( 120, 0.95 ) ;   // yellow, near the rim
        WheelPoint w = geo.toWheel( (int)p.x + 0.5, (int)p.y + 0.5 ) ;
        RgbColor expected = WheelColorModel.paletteColor( w.getRadius(), w.getAngle() ) ;
        int got = img.getRGB( (int)p.x, (int)p.y ) ;
        assertEquals( expected.getRed(),   ( got >> 16 ) & 0xFF, 2 ) ;
        assertEquals( expected.getGreen(), ( got >> 8  ) & 0xFF, 2 ) ;
        assertEquals( expected.getBlue(),  got & 0xFF,           2 ) ;
    }

    /** Between distant saturated paints the supply fill is less saturated than the ideal wheel. */
    @Test
    public void supplyFillIsMuddierInGaps() throws Exception {
        List<PaletteColor> supply = PaletteConfigReader.loadDefault() ;
        BufferedImage ideal  = WheelFill.render( geo, SIZE, SIZE, WheelFill.Mode.HUE_ANCHORS,   supply, () -> false ) ;
        BufferedImage actual = WheelFill.render( geo, SIZE, SIZE, WheelFill.Mode.SUPPLY_PAINTS, supply, () -> false ) ;
        double idealC = 0, actualC = 0 ;
        for( int a = -180; a < 180; a += 5 ) {
            Point2D.Double p = geo.toPixel( a, 0.9 ) ;
            idealC  += chroma( ideal.getRGB(  (int)p.x, (int)p.y ) ) ;
            actualC += chroma( actual.getRGB( (int)p.x, (int)p.y ) ) ;
        }
        assertTrue( "supply rim should be duller overall", actualC < idealC ) ;
    }

    @Test
    public void cancelReturnsNull() {
        assertNull( WheelFill.render( geo, SIZE, SIZE, WheelFill.Mode.HUE_ANCHORS, List.of(), () -> true ) ) ;
    }

    private static double chroma( int argb ) {
        return WheelColorModel.rgbToOklch( new RgbColor( ( argb >> 16 ) & 0xFF, ( argb >> 8 ) & 0xFF, argb & 0xFF ) )[1] ;
    }
}

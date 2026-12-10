package com.sandy.scratchpad.colorstudio.ui.wheel;

import com.sandy.scratchpad.colorstudio.colorwheel.WheelGeometry ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.PaintsLayer ;

import java.awt.geom.Point2D ;

/**
 * Finds the colour under the mouse. Paints that match the filter win over
 * dimmed ones; among those, the nearest centre wins.
 */
public class WheelHitTester {

    /** Extra px around a swatch that still counts as a hit. */
    private static final double SLOP_PX = 3 ;

    private final StudioModel model ;

    public WheelHitTester( StudioModel model ) {
        this.model = model ;
    }

    /** The paint at (x, y), or null. */
    public PaletteColor hit( WheelGeometry geo, double x, double y ) {
        double reach = PaintsLayer.swatchRadius( geo ) + SLOP_PX ;

        PaletteColor best      = null ;
        boolean      bestMatch = false ;
        double       bestDist  = Double.MAX_VALUE ;

        for( PaletteColor c : model.getSupply().getAll() ) {
            Point2D.Double p = geo.toPixel( c.toWheelPoint() ) ;
            double d = p.distance( x, y ) ;
            if( d > reach ) continue ;

            boolean match = model.matchesFilter( c.getName() ) ;
            if( best == null || ( match && !bestMatch ) || ( match == bestMatch && d < bestDist ) ) {
                best      = c ;
                bestMatch = match ;
                bestDist  = d ;
            }
        }
        return best ;
    }
}

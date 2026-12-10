package com.sandy.scratchpad.colorstudio.model;

import com.sandy.scratchpad.colorstudio.colorwheel.HueFamily ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteManager ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteQuery ;

import java.util.LinkedHashSet ;
import java.util.Set ;

/**
 * Which colours the wheel shows at full strength. Colours that don't match
 * are dimmed, never hidden. Immutable; change it with the with* methods.
 *
 * @param name      fuzzy name match (see {@link PaletteManager}); blank = any
 * @param family    hue family, or null for all
 * @param minR      only colours with r at least this
 * @param thetaFrom start of the hue range, degrees -180..180
 * @param thetaTo   end of the hue range; swept anticlockwise from thetaFrom,
 *                  so from &gt; to wraps through ±180
 */
public record WheelFilter( String name, HueFamily family, double minR,
                           int thetaFrom, int thetaTo ) {

    public static final WheelFilter NONE = new WheelFilter( "", null, 0, -180, 180 ) ;

    public WheelFilter {
        name = name == null ? "" : name ;
    }

    public boolean isNone() {
        return equals( NONE ) ;
    }

    public WheelFilter withName( String n )         { return new WheelFilter( n,    family, minR, thetaFrom, thetaTo ) ; }
    public WheelFilter withFamily( HueFamily f )    { return new WheelFilter( name, f,      minR, thetaFrom, thetaTo ) ; }
    public WheelFilter withMinR( double r )         { return new WheelFilter( name, family, r,    thetaFrom, thetaTo ) ; }
    public WheelFilter withTheta( int from, int to ) { return new WheelFilter( name, family, minR, from,      to      ) ; }

    /** Names of the supply paints that pass the filter, in supply order. */
    public Set<String> matchingNames( PaletteManager supply ) {
        PaletteQuery q = new PaletteQuery() ;
        if( !name.isBlank() )     q.name( name ) ;
        if( minR > 0 )            q.luminosity( minR, 1.0 ) ;
        if( hasThetaRange() )     q.angle( thetaFrom, thetaTo ) ;

        Set<String> names = new LinkedHashSet<>() ;
        for( PaletteColor c : supply.search( q ) ) {
            if( family == null || HueFamily.of( c.getTheta() ) == family ) {
                names.add( c.getName() ) ;
            }
        }
        return names ;
    }

    private boolean hasThetaRange() {
        return !( thetaFrom == -180 && thetaTo == 180 ) ;
    }
}

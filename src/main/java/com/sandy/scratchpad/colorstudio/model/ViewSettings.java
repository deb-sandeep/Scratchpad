package com.sandy.scratchpad.colorstudio.model;

/**
 * How things are shown. View state, so changes are not undoable.
 * Grows with later milestones (image clusters). Immutable.
 *
 * @param fillMode     continuous colour field behind the wheel
 * @param fillStrength opacity of the fill, 0.1 .. 1
 * @param showLabels   name every visible colour, not just the selected one
 * @param showGamut    draw the palette's achievable gamut on the wheel. Turning
 *                     it on selects {@link FillMode#GAMUT}; choosing that fill
 *                     turns it on, and turning the gamut off clears that fill.
 * @param paletteSort  order of the custom palette list
 */
public record ViewSettings( FillMode fillMode, double fillStrength, boolean showLabels,
                            boolean showGamut, PaletteSort paletteSort ) {

    public enum FillMode {
        OFF          ( "Off" ),
        HUE_ANCHORS  ( "Hue anchors" ),
        SUPPLY_PAINTS( "From supply paints" ),
        /** Hue anchors, but only inside the achievable gamut. */
        GAMUT        ( "Gamut fill" ) ;

        private final String label ;

        FillMode( String label ) { this.label = label ; }

        @Override
        public String toString() { return label ; }
    }

    public enum PaletteSort {
        THETA( "θ" ),
        R    ( "r" ),
        ADDED( "added" ) ;

        private final String label ;

        PaletteSort( String label ) { this.label = label ; }

        @Override
        public String toString() { return label ; }
    }

    public static final ViewSettings DEFAULT =
            new ViewSettings( FillMode.GAMUT, 0.6, false, true, PaletteSort.THETA ) ;

    public ViewSettings {
        fillStrength = Math.max( 0.1, Math.min( 1, fillStrength ) ) ;
    }

    public ViewSettings withFillMode( FillMode m ) {
        return new ViewSettings( m, fillStrength, showLabels, showGamut || m == FillMode.GAMUT, paletteSort ) ;
    }
    public ViewSettings withFillStrength( double s )     { return new ViewSettings( fillMode, s,            showLabels, showGamut, paletteSort ) ; }
    public ViewSettings withShowLabels( boolean b )      { return new ViewSettings( fillMode, fillStrength, b,          showGamut, paletteSort ) ; }
    public ViewSettings withShowGamut( boolean b ) {
        FillMode m = b ? FillMode.GAMUT : ( fillMode == FillMode.GAMUT ? FillMode.OFF : fillMode ) ;
        return new ViewSettings( m, fillStrength, showLabels, b, paletteSort ) ;
    }
    public ViewSettings withPaletteSort( PaletteSort s ) { return new ViewSettings( fillMode, fillStrength, showLabels, showGamut, s           ) ; }
}

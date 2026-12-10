package com.sandy.scratchpad.colorstudio.model;

import com.sandy.scratchpad.colorstudio.colorwheel.HueFamily ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteManager ;
import com.sandy.scratchpad.colorstudio.model.event.ModelEvent ;
import org.junit.Test ;

import java.util.ArrayList ;
import java.util.List ;
import java.util.Set ;

import static org.junit.Assert.* ;

public class WheelFilterTest {

    private final PaletteManager supply = new PaletteManager( List.of(
            new PaletteColor( "Ultramarine",     0.90,  -12, 0.38 ),
            new PaletteColor( "Burnt Sienna",    0.60, -155, 0.45 ),
            new PaletteColor( "Cadmium Yellow",  0.95,  125, 0.85 ),
            new PaletteColor( "Payne's Grey",    0.15,   -5, 0.32 ),
            new PaletteColor( "Cadmium Orange",  0.90,  178, 0.70 ) ) ) ;

    @Test
    public void noneMatchesEverything() {
        assertEquals( 5, WheelFilter.NONE.matchingNames( supply ).size() ) ;
        assertTrue( WheelFilter.NONE.isNone() ) ;
    }

    @Test
    public void nameIsCaseInsensitive() {
        assertEquals( Set.of( "Cadmium Yellow", "Cadmium Orange" ),
                      WheelFilter.NONE.withName( "CADMIUM" ).matchingNames( supply ) ) ;
    }

    @Test
    public void familyAndMinR() {
        assertEquals( Set.of( "Ultramarine", "Payne's Grey" ),
                      WheelFilter.NONE.withFamily( HueFamily.BLUE ).matchingNames( supply ) ) ;
        assertEquals( Set.of( "Ultramarine" ),
                      WheelFilter.NONE.withFamily( HueFamily.BLUE ).withMinR( 0.5 ).matchingNames( supply ) ) ;
    }

    @Test
    public void thetaRangeWrapsThroughOneEighty() {
        // from > to: the arc from 150 anticlockwise through ±180 to -150
        assertEquals( Set.of( "Burnt Sienna", "Cadmium Orange" ),
                      WheelFilter.NONE.withTheta( 150, -150 ).matchingNames( supply ) ) ;
        assertEquals( Set.of( "Ultramarine", "Payne's Grey" ),
                      WheelFilter.NONE.withTheta( -30, 30 ).matchingNames( supply ) ) ;
    }

    @Test
    public void modelFiresOnlyOnRealChanges() {
        StudioModel model = new StudioModel() ;
        model.setSupply( supply ) ;
        List<ModelEvent> events = new ArrayList<>() ;
        model.addListener( events::add ) ;

        model.setFilter( WheelFilter.NONE ) ;                     // no change
        model.setSelection( null ) ;                               // no change
        assertTrue( events.isEmpty() ) ;

        model.setFilter( WheelFilter.NONE.withMinR( 0.8 ) ) ;
        assertEquals( new ModelEvent.FilterChanged( WheelFilter.NONE.withMinR( 0.8 ), 3 ), events.get( 0 ) ) ;
        assertTrue( model.matchesFilter( "Ultramarine" ) ) ;
        assertFalse( model.matchesFilter( "Burnt Sienna" ) ) ;

        model.setSelection( "Burnt Sienna" ) ;
        assertEquals( new ModelEvent.SelectionChanged( "Burnt Sienna" ), events.get( 1 ) ) ;
        assertEquals( "Burnt Sienna", model.getSelectedPaint().orElseThrow().getName() ) ;
    }
}

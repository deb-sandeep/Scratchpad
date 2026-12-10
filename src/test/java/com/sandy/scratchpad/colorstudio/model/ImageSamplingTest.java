package com.sandy.scratchpad.colorstudio.model;

import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteManager ;
import com.sandy.scratchpad.colorstudio.image.ImageDocument ;
import com.sandy.scratchpad.colorstudio.model.event.ModelEvent ;
import org.junit.Test ;

import java.awt.image.BufferedImage ;
import java.io.File ;
import java.util.ArrayList ;
import java.util.List ;

import static org.junit.Assert.* ;

public class ImageSamplingTest {

    private final StudioModel model = new StudioModel() ;
    private final File photo = new File( "/photos/dusk.jpg" ) ;

    public ImageSamplingTest() throws Exception {
        model.setSupply( PaletteManager.fromDefaultConfig() ) ;
    }

    private ImageDocument doc( File f, int rgb ) {
        BufferedImage img = new BufferedImage( 40, 30, BufferedImage.TYPE_INT_RGB ) ;
        for( int y = 0; y < 30; y++ ) for( int x = 0; x < 40; x++ ) img.setRGB( x, y, x < 20 ? rgb : 0xFFFFFF ) ;
        return ImageDocument.of( f, img ) ;
    }

    @Test
    public void sampleAndMatch() {
        List<ModelEvent> events = new ArrayList<>() ;
        model.addListener( events::add ) ;
        model.openImage( photo ) ;
        model.sampleImage( 5, 5 ) ;                        // no pixels yet: ignored
        assertTrue( model.getImageSample().isEmpty() ) ;

        model.imageLoaded( doc( photo, 0x2A1BB3 ) ) ;
        model.sampleImage( 5, 5 ) ;
        assertEquals( "#2A1BB3", model.getImageSample().get().rgb().toHex() ) ;
        assertEquals( "Ultramarine", model.nearestSupplyPaint( model.getImageSample().get().rgb() ).get().name() ) ;
        assertTrue( model.nearestPaletteColour( model.getImageSample().get().rgb() ).isEmpty() ) ;   // empty palette

        model.sampleImage( 500, -3 ) ;                    // clamped to the image
        assertEquals( 39, model.getImageSample().get().x() ) ;
        assertEquals( 0, model.getImageSample().get().y() ) ;

        model.sampleImage( 5, 5 ) ;
        assertTrue( model.matchSample() ) ;
        Target t = model.getTarget().get() ;
        assertEquals( Target.Source.IMAGE, t.source() ) ;
        assertEquals( "#2A1BB3", t.rgb().toHex() ) ;
        assertTrue( events.stream().anyMatch( e -> e instanceof ModelEvent.TargetChanged ) ) ;
    }

    @Test
    public void aStaleLoadIsIgnoredAndASavedSampleComesBack() {
        model.restoreImage( new ImageState( photo, true, new ImageState.Pixel( 30, 10 ) ) ) ;
        model.imageLoaded( doc( new File( "/photos/other.jpg" ), 0 ) ) ;   // the user picked another file meanwhile
        assertTrue( model.getImageDocument().isEmpty() ) ;

        model.imageLoaded( doc( photo, 0x2A1BB3 ) ) ;
        assertEquals( "#FFFFFF", model.getImageSample().get().rgb().toHex() ) ;   // (30, 10) is in the white half
        assertTrue( model.getImageState().get().valueView() ) ;

        model.openImage( new File( "/photos/next.jpg" ) ) ;   // another image: sample cleared, value view kept
        assertTrue( model.getImageSample().isEmpty() ) ;
        assertNull( model.getImageState().get().sample() ) ;
        assertTrue( model.getImageState().get().valueView() ) ;

        model.clearImage() ;
        assertTrue( model.getImageState().isEmpty() ) ;
    }

    @Test
    public void aSampleOutsideASmallerImageIsDropped() {
        model.restoreImage( new ImageState( photo, false, new ImageState.Pixel( 400, 400 ) ) ) ;
        model.imageLoaded( doc( photo, 0 ) ) ;
        assertTrue( model.getImageSample().isEmpty() ) ;
        assertNull( model.getImageState().get().sample() ) ;
    }
}

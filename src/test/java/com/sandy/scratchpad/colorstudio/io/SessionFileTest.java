package com.sandy.scratchpad.colorstudio.io;

import com.sandy.scratchpad.colorstudio.io.SessionFile.Session ;
import org.junit.After ;
import org.junit.Test ;

import java.io.File ;
import java.io.IOException ;
import java.nio.file.Files ;
import java.util.List ;

import static org.junit.Assert.* ;

public class SessionFileTest {

    private final File root = java.nio.file.Files.createTempDirectory( "session-test" ).toFile() ;

    public SessionFileTest() throws java.io.IOException {}

    @After
    public void cleanUp() throws java.io.IOException {
        try( var paths = java.nio.file.Files.walk( root.toPath() ) ) {
            paths.sorted( java.util.Comparator.reverseOrder() ).forEach( q -> q.toFile().delete() ) ;
        }
    }

    private static Session sample( String palettePath ) {
        return new Session( palettePath,
                new SessionFile.Mixing( List.of( new SessionFile.Part( "Burnt Sienna", 2 ),
                                                 new SessionFile.Part( "mix:olive", 1 ) ),
                                        "Shadow", "wheel-vector", 0.4, "mix:olive" ),
                new SessionFile.TargetData( "#617A4C", 0.35, 70, 0.55, "HEX", "#617A4C" ),
                new SessionFile.Search( 2, false, true ),
                new SessionFile.View( "LIGHTNESS_SLICE", 0.8, true, false, "R", 0.55 ),
                new SessionFile.Filter( "sienna", List.of( "ORANGE", "RED" ), 0.2, -150, 30 ),
                "Burnt Sienna", null ) ;
    }

    @Test
    public void roundTripsWithThePaletteRelativeToTheSession() throws IOException {
        File dir      = new File( root, "work" ) ;
        assertTrue( dir.mkdirs() ) ;
        File palette  = new File( new File( dir, "palettes" ), "dusk.palette.json" ) ;
        File session  = new File( dir, "study.session.json" ) ;
        Session s     = sample( palette.getAbsolutePath() ) ;

        SessionFile.write( session, s ) ;
        String json = Files.readString( session.toPath() ) ;
        assertTrue( json, json.contains( "\"paletteFile\" : \"palettes" + File.separator + "dusk.palette.json\"" ) ) ;
        assertTrue( json.contains( "\"version\" : 1" ) ) ;
        assertFalse( "no mixes in a session", json.contains( "\"recipe\"" ) ) ;

        assertEquals( s, SessionFile.read( session ) ) ;
    }

    @Test
    public void noPaletteAndNoTarget() throws IOException {
        File f = new File( root, "empty.session.json" ) ;
        Session s = new Session( null, null, null, null, null, null, null, null ) ;
        SessionFile.write( f, s ) ;
        assertEquals( s, SessionFile.read( f ) ) ;
    }

    @Test
    public void refusesNewerOrMissingVersions() throws IOException {
        File newer = new File( root, "newer.session.json" ) ;
        Files.writeString( newer.toPath(), "{ \"version\": 99 }" ) ;
        try {
            SessionFile.read( newer ) ;
            fail() ;
        }
        catch( IOException e ) {
            assertTrue( e.getMessage(), e.getMessage().contains( "newer" ) ) ;
        }

        File none = new File( root, "none.session.json" ) ;
        Files.writeString( none.toPath(), "{ \"members\": [] }" ) ;
        try {
            SessionFile.read( none ) ;
            fail() ;
        }
        catch( IOException e ) {
            assertTrue( e.getMessage(), e.getMessage().contains( "version" ) ) ;
        }
    }

    @Test
    public void ignoresFieldsItDoesNotKnow() throws IOException {
        File f = new File( root, "extra.session.json" ) ;
        Files.writeString( f.toPath(), "{ \"version\": 1, \"selection\": \"Viridian Hue\", \"somethingNew\": 3 }" ) ;
        assertEquals( "Viridian Hue", SessionFile.read( f ).selection() ) ;
    }

    @Test
    public void names() {
        assertEquals( "study", SessionFile.nameFromFile( new File( "/a/study.session.json" ) ) ) ;
        assertEquals( "study.session.json", SessionFile.withExtension( new File( "/a/study" ) ).getName() ) ;
    }
}

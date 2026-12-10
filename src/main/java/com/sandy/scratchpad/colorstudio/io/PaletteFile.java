package com.sandy.scratchpad.colorstudio.io;

import com.fasterxml.jackson.annotation.JsonInclude ;
import com.fasterxml.jackson.core.JsonProcessingException ;
import com.fasterxml.jackson.databind.DeserializationFeature ;
import com.fasterxml.jackson.databind.ObjectMapper ;
import com.fasterxml.jackson.databind.SerializationFeature ;
import com.sandy.scratchpad.colorstudio.core.palette.ColorRef ;
import com.sandy.scratchpad.colorstudio.core.palette.CustomPalette ;

import java.io.File ;
import java.io.IOException ;
import java.nio.file.Files ;
import java.nio.file.StandardCopyOption ;
import java.util.ArrayList ;
import java.util.List ;
import java.util.Map ;
import java.util.function.Predicate ;

/**
 * Reads and writes custom palettes as {@code .palette.json}:
 * <pre>
 * {
 *   "version" : 1,
 *   "name"    : "landscape-dusk",
 *   "members" : [ "Ultramarine", "Burnt Sienna", "mix:1" ],
 *   "mixes"   : [ ]
 * }
 * </pre>
 * Members are colour ids (see {@link ColorRef}). Mixes used by members are
 * embedded from M4, so the file stands alone. Derived values (hex, r,
 * theta) are never written.
 */
public final class PaletteFile {

    public static final int    VERSION   = 1 ;
    public static final String EXTENSION = ".palette.json" ;

    /** A palette read from a file, plus the ids that couldn't be resolved and were dropped. */
    public record Loaded( String name, CustomPalette palette, List<String> unknownIds ) {}

    @JsonInclude( JsonInclude.Include.ALWAYS )
    record Dto( int version, String name, List<String> members, List<Map<String, Object>> mixes ) {}

    private static final ObjectMapper JSON = new ObjectMapper()
            .enable( SerializationFeature.INDENT_OUTPUT )
            .disable( DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES ) ;

    private PaletteFile() {}

    /**
     * @param isKnown true for colour ids that exist (supply paint names, and
     *                mix ids defined in the file from M4); other members are
     *                dropped and reported in {@link Loaded#unknownIds()}
     */
    public static Loaded read( File file, Predicate<String> isKnown ) throws IOException {
        Dto dto ;
        try {
            dto = JSON.readValue( file, Dto.class ) ;
        }
        catch( IOException e ) {
            String why = e instanceof JsonProcessingException j ? j.getOriginalMessage() : e.getMessage() ;
            throw new IOException( "Could not read " + file.getName() + ": " + why, e ) ;
        }
        if( dto.version() < 1 ) {
            throw new IOException( file.getName() + " has no valid \"version\"; is it a palette file?" ) ;
        }
        if( dto.version() > VERSION ) {
            throw new IOException( file.getName() + " was written by a newer Color Studio (format version "
                                   + dto.version() + ", this one reads up to " + VERSION + ")" ) ;
        }

        List<ColorRef> members = new ArrayList<>() ;
        List<String>   unknown = new ArrayList<>() ;
        for( String id : dto.members() == null ? List.<String>of() : dto.members() ) {
            if( id == null || id.isBlank() ) continue ;
            ColorRef ref = ColorRef.of( id ) ;
            if( !isKnown.test( id ) )    unknown.add( id ) ;
            else if( !members.contains( ref ) ) members.add( ref ) ;
        }
        String name = dto.name() == null || dto.name().isBlank() ? nameFromFile( file ) : dto.name() ;
        return new Loaded( name, new CustomPalette( members ), unknown ) ;
    }

    /**
     * Writes the palette, replacing the file in one step so a failed write
     * never leaves a half-written file behind.
     */
    public static void write( File file, String name, CustomPalette palette ) throws IOException {
        List<String> ids = new ArrayList<>() ;
        for( ColorRef ref : palette.members() ) ids.add( ref.id() ) ;
        Dto dto = new Dto( VERSION, name, ids, List.of() ) ;

        File dir = file.getAbsoluteFile().getParentFile() ;
        File tmp = File.createTempFile( ".palette-", ".tmp", dir ) ;
        try {
            JSON.writeValue( tmp, dto ) ;
            Files.move( tmp.toPath(), file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE ) ;
        }
        finally {
            Files.deleteIfExists( tmp.toPath() ) ;
        }
    }

    /** "landscape-dusk.palette.json" → "landscape-dusk". */
    public static String nameFromFile( File file ) {
        String n = file.getName() ;
        if( n.endsWith( EXTENSION ) ) return n.substring( 0, n.length() - EXTENSION.length() ) ;
        int dot = n.lastIndexOf( '.' ) ;
        return dot > 0 ? n.substring( 0, dot ) : n ;
    }

    /** Adds the {@value #EXTENSION} extension if the name doesn't already end with it. */
    public static File withExtension( File file ) {
        return file.getName().endsWith( EXTENSION ) ? file
               : new File( file.getParentFile(), nameFromFile( file ) + EXTENSION ) ;
    }
}

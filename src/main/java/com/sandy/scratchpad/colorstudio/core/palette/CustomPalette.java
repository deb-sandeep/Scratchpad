package com.sandy.scratchpad.colorstudio.core.palette;

import java.util.ArrayList ;
import java.util.List ;

/**
 * The user's working set of colours: an ordered list of member refs, in the
 * order they were added. It defines the achievable gamut and seeds the
 * optimal-mix search. Mixes are added to it in M4.
 *
 * Immutable: every edit returns a new palette, which makes undo a matter of
 * keeping the old value. The palette's name is not part of it: the name
 * comes from the file and is not something undo should change.
 *
 * @param members colour refs, no duplicates, in insertion order
 */
public record CustomPalette( List<ColorRef> members ) {

    public static final CustomPalette EMPTY = new CustomPalette( List.of() ) ;

    public CustomPalette {
        members = List.copyOf( members ) ;
        if( members.stream().distinct().count() != members.size() ) {
            throw new IllegalArgumentException( "Palette has duplicate members: " + members ) ;
        }
    }

    public boolean contains( ColorRef ref ) {
        return members.contains( ref ) ;
    }

    public int size() {
        return members.size() ;
    }

    public long mixCount() {
        return members.stream().filter( m -> m instanceof ColorRef.MixRef ).count() ;
    }

    /** Adds at the end; unchanged if already a member. */
    public CustomPalette withAdded( ColorRef ref ) {
        if( contains( ref ) ) return this ;
        List<ColorRef> list = new ArrayList<>( members ) ;
        list.add( ref ) ;
        return new CustomPalette( list ) ;
    }

    /** Unchanged if not a member. */
    public CustomPalette withRemoved( ColorRef ref ) {
        if( !contains( ref ) ) return this ;
        List<ColorRef> list = new ArrayList<>( members ) ;
        list.remove( ref ) ;
        return new CustomPalette( list ) ;
    }

    /**
     * Moves a member so it ends up at index {@code to} (in the resulting
     * list). Indexes outside the list are clamped.
     */
    public CustomPalette withMoved( int from, int to ) {
        if( from < 0 || from >= members.size() ) return this ;
        List<ColorRef> list = new ArrayList<>( members ) ;
        ColorRef ref = list.remove( from ) ;
        list.add( Math.max( 0, Math.min( list.size(), to ) ), ref ) ;
        return new CustomPalette( list ) ;
    }
}

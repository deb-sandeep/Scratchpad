package com.sandy.scratchpad.colorstudio.model;

import java.io.File ;
import java.util.Objects ;

/**
 * The reference image as the session sees it: which file, whether the value
 * view is on, the value study (how many values; 0 when off), whether the grid
 * is drawn over it, and where the eyedropper last sampled. Plain values; the
 * pixels live in an {@link com.sandy.scratchpad.colorstudio.image.ImageDocument}
 * that the UI loads.
 *
 * @param grid   true if the grid is drawn over the image (its columns, rows and colour are app preferences)
 * @param sample the sampled pixel, in the image's own coordinates, or null
 */
public record ImageState( File path, boolean valueView, int valueStudy, boolean grid, Pixel sample ) {

    /** A pixel position in image coordinates. */
    public record Pixel( int x, int y ) {}

    public ImageState {
        Objects.requireNonNull( path ) ;
        if( valueStudy < 0 ) throw new IllegalArgumentException( "valueStudy: " + valueStudy ) ;
    }

    /** With the grid off. */
    public ImageState( File path, boolean valueView, int valueStudy, Pixel sample ) {
        this( path, valueView, valueStudy, false, sample ) ;
    }

    /** With the value study and the grid off. */
    public ImageState( File path, boolean valueView, Pixel sample ) {
        this( path, valueView, 0, false, sample ) ;
    }

    /** True if the value study is on. */
    public boolean studyOn() { return valueStudy > 0 ; }

    public ImageState withValueView( boolean b ) { return new ImageState( path, b, valueStudy, grid, sample ) ; }
    public ImageState withValueStudy( int n )    { return new ImageState( path, valueView, n, grid, sample ) ; }
    public ImageState withGrid( boolean g )      { return new ImageState( path, valueView, valueStudy, g, sample ) ; }
    public ImageState withSample( Pixel p )      { return new ImageState( path, valueView, valueStudy, grid, p ) ; }
    public ImageState withPath( File f )         { return new ImageState( f, valueView, valueStudy, grid, sample ) ; }
}

package com.sandy.scratchpad.colorstudio.model;

import java.io.File ;
import java.util.Objects ;

/**
 * The reference image as the session sees it: which file, whether the value
 * view is on, and where the eyedropper last sampled. Plain values; the
 * pixels live in an {@link com.sandy.scratchpad.colorstudio.image.ImageDocument}
 * that the UI loads.
 *
 * @param sample the sampled pixel, in the image's own coordinates, or null
 */
public record ImageState( File path, boolean valueView, Pixel sample ) {

    /** A pixel position in image coordinates. */
    public record Pixel( int x, int y ) {}

    public ImageState {
        Objects.requireNonNull( path ) ;
    }

    public ImageState withValueView( boolean b ) { return new ImageState( path, b, sample ) ; }
    public ImageState withSample( Pixel p )      { return new ImageState( path, valueView, p ) ; }
}

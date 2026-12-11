package com.sandy.scratchpad.colorstudio.model;

import java.io.File ;
import java.util.Objects ;

/**
 * The reference image as the session sees it: which file, whether the value
 * view is on, the value study (how many values; 0 when off), whether the grid
 * is drawn over it, the crop (the part of the file in use), the line sketch
 * (its level of detail; 0 when off), and where the eyedropper last sampled. Plain values; the
 * pixels live in an {@link com.sandy.scratchpad.colorstudio.image.ImageDocument}
 * that the UI loads.
 *
 * @param grid   true if the grid is drawn over the image (its columns, rows and colour are app preferences)
 * @param crop   the part of the file's pixels in use, or null for all of them. The
 *               crop is logical: the file is unchanged, and everything else
 *               (sample, value study, saving) works on the cropped image
 * @param lineSketch 0 when off; else the line sketch's detail, 1 (only the big shapes) to 10 (fine detail)
 * @param sample the sampled pixel, in the (cropped) image's own coordinates, or null
 */
public record ImageState( File path, boolean valueView, int valueStudy, boolean grid, Crop crop, int lineSketch,
                          Pixel sample ) {

    /** A pixel position in image coordinates. */
    public record Pixel( int x, int y ) {}

    /** A rectangle of the file's pixels. */
    public record Crop( int x, int y, int width, int height ) {
        public Crop {
            if( x < 0 || y < 0 || width < 1 || height < 1 )
                throw new IllegalArgumentException( "crop: " + x + "," + y + " " + width + "×" + height ) ;
        }

        /** True if it lies within an image of this size. */
        public boolean fits( int imageWidth, int imageHeight ) {
            return x + width <= imageWidth && y + height <= imageHeight ;
        }

        /** True if it is the whole of an image of this size (so no crop at all). */
        public boolean isWhole( int imageWidth, int imageHeight ) {
            return x == 0 && y == 0 && width == imageWidth && height == imageHeight ;
        }
    }

    public ImageState {
        Objects.requireNonNull( path ) ;
        if( valueStudy < 0 ) throw new IllegalArgumentException( "valueStudy: " + valueStudy ) ;
        if( lineSketch < 0 ) throw new IllegalArgumentException( "lineSketch: " + lineSketch ) ;
    }

    /** With the line sketch off. */
    public ImageState( File path, boolean valueView, int valueStudy, boolean grid, Crop crop, Pixel sample ) {
        this( path, valueView, valueStudy, grid, crop, 0, sample ) ;
    }

    /** Not cropped. */
    public ImageState( File path, boolean valueView, int valueStudy, boolean grid, Pixel sample ) {
        this( path, valueView, valueStudy, grid, null, 0, sample ) ;
    }

    /** With the grid off. */
    public ImageState( File path, boolean valueView, int valueStudy, Pixel sample ) {
        this( path, valueView, valueStudy, false, null, 0, sample ) ;
    }

    /** With the value study and the grid off. */
    public ImageState( File path, boolean valueView, Pixel sample ) {
        this( path, valueView, 0, false, null, 0, sample ) ;
    }

    /** True if the value study is on. */
    public boolean studyOn() { return valueStudy > 0 ; }

    /** True if the line sketch is on. */
    public boolean sketchOn() { return lineSketch > 0 ; }

    public ImageState withValueView( boolean b ) { return new ImageState( path, b, valueStudy, grid, crop, lineSketch, sample ) ; }
    public ImageState withValueStudy( int n )    { return new ImageState( path, valueView, n, grid, crop, lineSketch, sample ) ; }
    public ImageState withGrid( boolean g )      { return new ImageState( path, valueView, valueStudy, g, crop, lineSketch, sample ) ; }
    public ImageState withCrop( Crop c )         { return new ImageState( path, valueView, valueStudy, grid, c, lineSketch, sample ) ; }
    public ImageState withLineSketch( int d )    { return new ImageState( path, valueView, valueStudy, grid, crop, d, sample ) ; }
    public ImageState withSample( Pixel p )      { return new ImageState( path, valueView, valueStudy, grid, crop, lineSketch, p ) ; }
    public ImageState withPath( File f )         { return new ImageState( f, valueView, valueStudy, grid, crop, lineSketch, sample ) ; }
}

package com.sandy.scratchpad.colorstudio.image;

import com.sandy.scratchpad.colorstudio.colorwheel.RgbColor ;
import com.sandy.scratchpad.colorstudio.image.filter.ValueView ;
import com.sandy.scratchpad.colorstudio.image.sampling.Sampler ;

import javax.imageio.ImageIO ;
import java.awt.Color ;
import java.awt.Graphics2D ;
import java.awt.image.BufferedImage ;
import java.io.File ;
import java.io.IOException ;
import java.util.Objects ;
import java.util.Optional ;
import java.util.function.BooleanSupplier ;

/**
 * A reference image: where it came from and its pixels, plus renders made
 * from it (so far the value view). The way into the image subsystem for the
 * rest of the app.
 *
 * The pixels are never changed: operations (M8) will be renders on top.
 * Loading and rendering are synchronous; the UI runs them in the background.
 */
public final class ImageDocument {

    private final File          source ;
    private final BufferedImage original ;   // TYPE_INT_RGB; treat as read-only
    private volatile BufferedImage value ;   // the value view, made on first use

    private ImageDocument( File source, BufferedImage original ) {
        this.source   = source ;
        this.original = original ;
    }

    /**
     * Reads an image file (anything ImageIO reads: PNG, JPEG, GIF, BMP…).
     * Transparent parts are put over white, like paper.
     */
    public static ImageDocument load( File file ) throws IOException {
        BufferedImage img ;
        try {
            img = ImageIO.read( file ) ;
        }
        catch( IOException e ) {
            throw new IOException( "Could not read " + file.getName() + ": " + e.getMessage(), e ) ;
        }
        if( img == null ) throw new IOException( file.getName() + " is not an image this app can read" ) ;
        return of( file, img ) ;
    }

    /** An image already in memory (for tests and tools). */
    public static ImageDocument of( File source, BufferedImage img ) {
        Objects.requireNonNull( img ) ;
        return new ImageDocument( source, toRgb( img ) ) ;
    }

    public File source() {
        return source ;
    }

    public int width()  { return original.getWidth() ;  }
    public int height() { return original.getHeight() ; }

    /** The pixels. Shared, not copied: don't draw into it. */
    public BufferedImage original() {
        return original ;
    }

    /**
     * The value (greyscale) view: each pixel a grey of the same perceived
     * lightness. Made on first call, which takes a moment on a large image.
     *
     * @return the image, or empty if cancelled
     */
    public Optional<BufferedImage> valueImage( BooleanSupplier cancelled ) {
        BufferedImage v = value ;
        if( v == null ) {
            v = ValueView.of( original, cancelled ) ;
            if( v == null ) return Optional.empty() ;
            value = v ;
        }
        return Optional.of( v ) ;
    }

    /** The value view if it has been made already. */
    public Optional<BufferedImage> valueImageIfReady() {
        return Optional.ofNullable( value ) ;
    }

    /** True if (x, y) is a pixel of the image. */
    public boolean contains( int x, int y ) {
        return x >= 0 && y >= 0 && x < width() && y < height() ;
    }

    /**
     * The colour at (x, y): the average of the {@value Sampler#SIZE}×{@value Sampler#SIZE}
     * pixels around it, always from the original pixels (never the value view).
     */
    public RgbColor sample( int x, int y ) {
        return Sampler.average( original, x, y, Sampler.SIZE ) ;
    }

    private static BufferedImage toRgb( BufferedImage img ) {
        if( img.getType() == BufferedImage.TYPE_INT_RGB ) return img ;
        BufferedImage out = new BufferedImage( img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB ) ;
        Graphics2D g = out.createGraphics() ;
        g.setColor( Color.WHITE ) ;
        g.fillRect( 0, 0, out.getWidth(), out.getHeight() ) ;
        g.drawImage( img, 0, 0, null ) ;
        g.dispose() ;
        return out ;
    }
}

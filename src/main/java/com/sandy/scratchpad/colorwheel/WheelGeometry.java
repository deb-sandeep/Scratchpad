package com.sandy.scratchpad.colorwheel;

import java.awt.geom.Point2D ;

/**
 * Maps wheel coordinates (angle, radius) to image pixel coordinates.
 * This is the single place where the wheel convention lives:
 *
 *   - Blue is at north (0 degrees).
 *   - Angles are positive anticlockwise, negative clockwise.
 *   - Red is at -120, yellow at +120.
 *   - Radius 1.0 is the rim of the wheel.
 *
 * Every layer must go through this class to position things, so that the
 * convention never gets duplicated.
 */
public class WheelGeometry {

    private final int    imageSize ;   // Square image, width == height
    private final double centerX ;
    private final double centerY ;
    private final double wheelRadiusPx ;

    public WheelGeometry( int imageSize, int marginPx ) {
        this.imageSize     = imageSize ;
        this.centerX       = imageSize / 2.0 ;
        this.centerY       = imageSize / 2.0 ;
        this.wheelRadiusPx = imageSize / 2.0 - marginPx ;
    }

    public int    getImageSize()     { return imageSize ;     }
    public double getCenterX()       { return centerX ;       }
    public double getCenterY()       { return centerY ;       }
    public double getWheelRadiusPx() { return wheelRadiusPx ; }

    public Point2D.Double getCenter() {
        return new Point2D.Double( centerX, centerY ) ;
    }

    /**
     * Converts a wheel coordinate to a pixel location.
     *
     * With θ measured anticlockwise from north and screen y growing
     * downwards:
     *     x = cx - r·R·sin θ
     *     y = cy - r·R·cos θ
     */
    public Point2D.Double toPixel( double angleDeg, double radius ) {
        double theta = Math.toRadians( angleDeg ) ;
        double rPx   = radius * wheelRadiusPx ;
        return new Point2D.Double( centerX - rPx * Math.sin( theta ),
                                   centerY - rPx * Math.cos( theta ) ) ;
    }

    public Point2D.Double toPixel( WheelPoint p ) {
        return toPixel( p.getAngle(), p.getRadius() ) ;
    }

    /** Inverse of {@link #toPixel}. Angle is normalised to (-180, 180]. */
    public WheelPoint toWheel( double px, double py ) {
        double dx = centerX - px ;
        double dy = centerY - py ;
        double radius = Math.hypot( dx, dy ) / wheelRadiusPx ;
        double angle  = Math.toDegrees( Math.atan2( dx, dy ) ) ;
        if( angle <= -180 ) angle += 360 ;
        return new WheelPoint( angle, radius ) ;
    }
}

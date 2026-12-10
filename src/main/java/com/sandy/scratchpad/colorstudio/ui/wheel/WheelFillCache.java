package com.sandy.scratchpad.colorstudio.ui.wheel;

import com.sandy.scratchpad.colorstudio.colorwheel.WheelFill ;
import com.sandy.scratchpad.colorstudio.colorwheel.WheelGeometry ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteManager ;
import com.sandy.scratchpad.colorstudio.model.ViewSettings.FillMode ;

import javax.swing.SwingWorker ;
import java.awt.image.BufferedImage ;
import java.util.Objects ;

/**
 * Keeps the rendered wheel fill and rebuilds it in the background when the
 * wheel size, the fill mode or the supply changes. Theme changes don't
 * need a rebuild: the fill is drawn over the themed background.
 *
 * Event-thread only. A newer request cancels a rebuild still running.
 */
public class WheelFillCache {

    /** A fill image and the wheel geometry it was rendered for (in image coordinates). */
    public record Rendered( BufferedImage image, WheelGeometry geometry ) {}

    private record Key( int size, FillMode mode, PaletteManager supply ) {}

    private final Runnable onReady ;

    private Rendered current ;
    private Key      currentKey ;
    private Key      pendingKey ;
    private SwingWorker<Rendered, Void> worker ;

    /** @param onReady called on the event thread when a new image is ready (e.g. repaint) */
    public WheelFillCache( Runnable onReady ) {
        this.onReady = onReady ;
    }

    /**
     * The best fill available now for this wheel. Starts a rebuild if the
     * cached one doesn't match; meanwhile returns the stale image (callers
     * scale it to fit) or null if there is none yet.
     */
    public Rendered get( WheelGeometry geo, FillMode mode, PaletteManager supply ) {
        int  size = (int)Math.ceil( 2 * geo.getWheelRadiusPx() ) + 2 ;
        Key  key  = new Key( size, mode, supply ) ;

        if( key.equals( currentKey ) ) return current ;
        if( !key.equals( pendingKey ) ) startBuild( key ) ;
        return Objects.equals( currentKey == null ? null : currentKey.mode(), mode ) ? current : null ;
    }

    private void startBuild( Key key ) {
        if( worker != null ) worker.cancel( false ) ;
        pendingKey = key ;

        WheelFill.Mode fillMode = key.mode() == FillMode.SUPPLY_PAINTS
                                  ? WheelFill.Mode.SUPPLY_PAINTS : WheelFill.Mode.HUE_ANCHORS ;
        WheelGeometry imageGeo = new WheelGeometry( key.size(), 1 ) ;

        worker = new SwingWorker<>() {
            @Override
            protected Rendered doInBackground() {
                BufferedImage img = WheelFill.render( imageGeo, key.size(), key.size(), fillMode,
                                                      key.supply().getAll(), this::isCancelled ) ;
                return img == null ? null : new Rendered( img, imageGeo ) ;
            }

            @Override
            protected void done() {
                if( isCancelled() || this != worker ) return ;
                try {
                    Rendered r = get() ;
                    if( r != null ) {
                        current    = r ;
                        currentKey = key ;
                        pendingKey = null ;
                        onReady.run() ;
                    }
                }
                catch( Exception e ) {
                    pendingKey = null ;   // let the next paint try again
                }
            }
        } ;
        worker.execute() ;
    }
}

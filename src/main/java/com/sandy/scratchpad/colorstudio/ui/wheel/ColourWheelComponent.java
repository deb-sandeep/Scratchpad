package com.sandy.scratchpad.colorstudio.ui.wheel;

import com.sandy.scratchpad.colorstudio.colorwheel.WheelGeometry ;
import com.sandy.scratchpad.colorstudio.colorwheel.layers.Layer ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.model.event.ModelEvent ;
import com.sandy.scratchpad.colorstudio.ui.StudioActions ;
import com.sandy.scratchpad.colorstudio.model.ColorInfo ;
import com.sandy.scratchpad.colorstudio.ui.common.ColorMenu ;
import com.sandy.scratchpad.colorstudio.ui.common.ColorTransfer ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.GamutLayer ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.LiveMixLayer ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.MixesLayer ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.PaintsLayer ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.WheelBackgroundLayer ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.WheelFillLayer ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.WheelFrameLayer ;

import javax.swing.JComponent ;
import javax.swing.TransferHandler ;
import java.awt.Point ;
import java.awt.datatransfer.Transferable ;
import java.awt.Cursor ;
import java.awt.Dimension ;
import java.awt.Graphics ;
import java.awt.Graphics2D ;
import java.awt.RenderingHints ;
import java.awt.event.MouseAdapter ;
import java.awt.event.MouseEvent ;
import java.util.List ;

/**
 * The colour wheel, drawn as a stack of {@link Layer}s (bottom first):
 * background, fill, frame, achievable gamut, paints, palette mixes, live
 * mix. Later milestones add image clusters and the target.
 *
 * Click a colour to select it, double-click (or Ctrl-Shift-click) to add
 * it to the mix, Ctrl-click to add it to the palette, drag it to the mixing pane or the
 * palette list, right-click for a menu. Hover for its name, r and theta.
 */
public class ColourWheelComponent extends JComponent {

    /** Room around the wheel for angle and hue-name labels, as a fraction of the square side. */
    private static final double MARGIN_FRAC = 0.11 ;

    private static final int DRAG_START_PX = 6 ;

    private final StudioModel    model ;
    private final WheelHitTester hits ;
    private final List<Layer>    layers ;
    private final LocatePulse    locate = new LocatePulse( this::repaint ) ;

    private String pressedId ;
    private Point  pressedPoint ;

    public ColourWheelComponent( StudioModel model, StudioActions actions ) {
        this.model = model ;
        this.hits  = new WheelHitTester( model ) ;
        ColorMenu paintMenu = new ColorMenu( model, true ) ;

        WheelFillCache fill = new WheelFillCache( this::repaint ) ;
        layers = List.of(
                new WheelBackgroundLayer(),
                new WheelFillLayer( model, fill ),
                new WheelFrameLayer(),
                new GamutLayer( model ),
                new PaintsLayer( model ),
                new MixesLayer( model ),
                new LiveMixLayer( model ) ) ;
        setTransferHandler( new DragOut() ) ;

        setOpaque( false ) ;
        setMinimumSize( new Dimension( 200, 200 ) ) ;
        setPreferredSize( new Dimension( 520, 520 ) ) ;
        setToolTipText( "" ) ;   // Registers with the tooltip manager; text comes from getToolTipText(MouseEvent)

        model.addListener( e -> {
            if( e instanceof ModelEvent.LocateRequested l ) locate.start( l.point() ) ;
            if( e instanceof ModelEvent.SelectionChanged ||
                e instanceof ModelEvent.FilterChanged    ||
                e instanceof ModelEvent.ViewChanged      ||
                e instanceof ModelEvent.PaletteChanged   ||
                e instanceof ModelEvent.MixingChanged    ||
                e instanceof ModelEvent.SupplyLoaded ) {
                repaint() ;
            }
        } ) ;

        MouseAdapter mouse = new MouseAdapter() {
            // Handled on press. The button is checked directly rather than
            // isPopupTrigger(), because on macOS Ctrl-click is also a popup
            // trigger and here Ctrl-click means "add to palette".
            @Override
            public void mousePressed( MouseEvent e ) {
                pressedId    = null ;
                String id = idAt( e ) ;
                if( id == null ) return ;

                if( e.getButton() == MouseEvent.BUTTON3 ) {
                    paintMenu.show( id, ColourWheelComponent.this, e.getX(), e.getY() ) ;
                }
                else if( e.getButton() == MouseEvent.BUTTON1 ) {
                    if( e.isControlDown() && e.isShiftDown() ) paintMenu.addToMix( id ) ;
                    else if( e.isControlDown() )               paintMenu.addToPalette( id ) ;
                    else if( e.getClickCount() == 2 )          paintMenu.addToMix( id ) ;   // the first click already selected it
                    else {
                        model.setSelection( id ) ;
                        pressedId    = id ;          // a drag from here carries the colour
                        pressedPoint = e.getPoint() ;
                    }
                }
            }

            @Override
            public void mouseDragged( MouseEvent e ) {
                if( pressedId != null && pressedPoint.distance( e.getPoint() ) > DRAG_START_PX ) {
                    getTransferHandler().exportAsDrag( ColourWheelComponent.this, e, TransferHandler.COPY ) ;
                    pressedPoint = new Point( Integer.MIN_VALUE / 2, 0 ) ;   // once per press
                }
            }

            @Override
            public void mouseMoved( MouseEvent e ) {
                setCursor( idAt( e ) != null ? Cursor.getPredefinedCursor( Cursor.HAND_CURSOR )
                                             : Cursor.getDefaultCursor() ) ;
            }
        } ;
        addMouseListener( mouse ) ;
        addMouseMotionListener( mouse ) ;
    }

    /** The wheel's geometry at the current size. */
    public WheelGeometry geometry() {
        return WheelGeometry.forBounds( getWidth(), getHeight(), MARGIN_FRAC ) ;
    }

    @Override
    public String getToolTipText( MouseEvent e ) {
        ColorInfo c = model.describe( idAt( e ) ).orElse( null ) ;
        if( c == null ) return null ;
        return String.format( "<html>%s%s · r %.2f · θ %d°<br><small>Double-click: add to mix · Ctrl-click: add to palette · "
                              + "drag to the mix or palette · right-click: more</small></html>",
                              c.name(), c.isMix() ? " (mix)" : "", c.color().r(), Math.round( c.color().theta() ) ) ;
    }

    @Override
    protected void paintComponent( Graphics g0 ) {
        Graphics2D g = (Graphics2D) g0.create() ;
        try {
            g.setRenderingHint( RenderingHints.KEY_ANTIALIASING,      RenderingHints.VALUE_ANTIALIAS_ON ) ;
            g.setRenderingHint( RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON ) ;
            g.setRenderingHint( RenderingHints.KEY_STROKE_CONTROL,    RenderingHints.VALUE_STROKE_PURE ) ;
            g.setRenderingHint( RenderingHints.KEY_INTERPOLATION,     RenderingHints.VALUE_INTERPOLATION_BILINEAR ) ;

            WheelGeometry geo = geometry() ;
            for( Layer layer : layers ) {
                Graphics2D lg = (Graphics2D) g.create() ;   // Layers can't leak state into each other
                try {
                    layer.render( lg, geo ) ;
                }
                finally {
                    lg.dispose() ;
                }
            }
            locate.paint( g, geo ) ;
        }
        finally {
            g.dispose() ;
        }
    }

    private String idAt( MouseEvent e ) {
        return hits.hitId( geometry(), e.getX(), e.getY() ) ;
    }

    /** Drags carry the pressed colour to the mixing pane or the palette list. */
    private class DragOut extends TransferHandler {
        @Override
        public int getSourceActions( JComponent c ) {
            return COPY ;
        }

        @Override
        protected Transferable createTransferable( JComponent c ) {
            return pressedId == null ? null : new ColorTransfer( pressedId, ColourWheelComponent.this ) ;
        }
    }
}

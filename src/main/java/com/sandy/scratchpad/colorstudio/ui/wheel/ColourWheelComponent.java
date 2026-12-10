package com.sandy.scratchpad.colorstudio.ui.wheel;

import com.sandy.scratchpad.colorstudio.colorwheel.WheelGeometry ;
import com.sandy.scratchpad.colorstudio.colorwheel.layers.Layer ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.model.event.ModelEvent ;
import com.sandy.scratchpad.colorstudio.ui.StudioActions ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.GamutLayer ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.PaintsLayer ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.WheelBackgroundLayer ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.WheelFillLayer ;
import com.sandy.scratchpad.colorstudio.ui.wheel.layers.WheelFrameLayer ;

import javax.swing.JComponent ;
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
 * background, fill, frame, achievable gamut, paints. Later milestones add
 * image clusters, live mix and target layers.
 *
 * Click a paint to select it, Ctrl-click to add it to the palette,
 * Ctrl-Shift-click to add it to the mix, right-click for a menu. Hover for
 * its name, r and theta.
 */
public class ColourWheelComponent extends JComponent {

    /** Room around the wheel for angle and hue-name labels, as a fraction of the square side. */
    private static final double MARGIN_FRAC = 0.11 ;

    private final StudioModel    model ;
    private final WheelHitTester hits ;
    private final List<Layer>    layers ;

    public ColourWheelComponent( StudioModel model, StudioActions actions ) {
        this.model = model ;
        this.hits  = new WheelHitTester( model ) ;
        WheelPaintMenu paintMenu = new WheelPaintMenu( model, actions ) ;

        WheelFillCache fill = new WheelFillCache( this::repaint ) ;
        layers = List.of(
                new WheelBackgroundLayer(),
                new WheelFillLayer( model, fill ),
                new WheelFrameLayer(),
                new GamutLayer( model ),
                new PaintsLayer( model ) ) ;

        setOpaque( false ) ;
        setMinimumSize( new Dimension( 200, 200 ) ) ;
        setPreferredSize( new Dimension( 520, 520 ) ) ;
        setToolTipText( "" ) ;   // Registers with the tooltip manager; text comes from getToolTipText(MouseEvent)

        model.addListener( e -> {
            if( e instanceof ModelEvent.SelectionChanged ||
                e instanceof ModelEvent.FilterChanged    ||
                e instanceof ModelEvent.ViewChanged      ||
                e instanceof ModelEvent.PaletteChanged   ||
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
                PaletteColor c = paintAt( e ) ;
                if( c == null ) return ;

                if( e.getButton() == MouseEvent.BUTTON3 ) {
                    paintMenu.show( c, ColourWheelComponent.this, e.getX(), e.getY() ) ;
                }
                else if( e.getButton() == MouseEvent.BUTTON1 ) {
                    if( e.isControlDown() && e.isShiftDown() ) paintMenu.addToMix( c ) ;
                    else if( e.isControlDown() )               paintMenu.addToPalette( c ) ;
                    else                                       model.setSelection( c.getName() ) ;
                }
            }

            @Override
            public void mouseMoved( MouseEvent e ) {
                setCursor( paintAt( e ) != null ? Cursor.getPredefinedCursor( Cursor.HAND_CURSOR )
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
        PaletteColor c = paintAt( e ) ;
        if( c == null ) return null ;
        return String.format( "<html>%s · r %.2f · θ %d°<br><small>Ctrl-click: add to palette · Ctrl-Shift-click: add to mix · right-click: more</small></html>",
                              c.getName(), c.getR(), Math.round( c.getTheta() ) ) ;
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
        }
        finally {
            g.dispose() ;
        }
    }

    private PaletteColor paintAt( MouseEvent e ) {
        return hits.hit( geometry(), e.getX(), e.getY() ) ;
    }
}

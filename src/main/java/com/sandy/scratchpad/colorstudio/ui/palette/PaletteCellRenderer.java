package com.sandy.scratchpad.colorstudio.ui.palette;

import com.formdev.flatlaf.FlatClientProperties ;
import com.sandy.scratchpad.colorstudio.colorwheel.HueFamily ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.core.palette.ColorRef ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.ui.common.SwatchIcon ;

import javax.swing.BorderFactory ;
import javax.swing.JLabel ;
import javax.swing.JList ;
import javax.swing.JPanel ;
import javax.swing.ListCellRenderer ;
import javax.swing.UIManager ;
import java.awt.BorderLayout ;
import java.awt.Color ;
import java.awt.Component ;
import java.awt.GridLayout ;

/**
 * One palette row:
 * <pre>
 *  ( ● )  Burnt Sienna                       ×
 *         r 0.60 · θ -155° · Orange
 * </pre>
 * The × removes the colour (see {@link PaletteListPanel}, which owns the
 * click handling; a renderer can't receive clicks).
 */
class PaletteCellRenderer implements ListCellRenderer<ColorRef> {

    /** Width of the × zone at the right of each row, in px. */
    static final int REMOVE_ZONE = 32 ;

    private static final int SWATCH = 28 ;

    private final StudioModel model ;

    private final JPanel row     = new JPanel( new BorderLayout( 10, 0 ) ) ;
    private final JLabel swatch  = new JLabel() ;
    private final JLabel name    = new JLabel() ;
    private final JLabel subline = new JLabel() ;
    private final JLabel remove  = new JLabel( "×", JLabel.CENTER ) ;

    PaletteCellRenderer( StudioModel model ) {
        this.model = model ;

        subline.putClientProperty( FlatClientProperties.STYLE_CLASS, "small" ) ;
        remove .putClientProperty( FlatClientProperties.STYLE_CLASS, "large" ) ;
        remove .setPreferredSize( new java.awt.Dimension( REMOVE_ZONE - 10, SWATCH ) ) ;

        JPanel text = new JPanel( new GridLayout( 2, 1 ) ) ;
        text.setOpaque( false ) ;
        text.add( name ) ;
        text.add( subline ) ;

        row.setBorder( BorderFactory.createEmptyBorder( 5, 10, 5, 10 ) ) ;
        row.add( swatch, BorderLayout.WEST ) ;
        row.add( text,   BorderLayout.CENTER ) ;
        row.add( remove, BorderLayout.EAST ) ;
    }

    @Override
    public Component getListCellRendererComponent( JList<? extends ColorRef> list, ColorRef ref,
                                                   int index, boolean selected, boolean focused ) {
        PaletteColor paint = ref instanceof ColorRef.PaintRef p ? model.findPaint( p.name() ).orElse( null ) : null ;

        name.setText( model.displayName( ref ) ) ;
        if( paint != null ) {
            swatch .setIcon( SwatchIcon.circle( SWATCH, paint.getRgb().toAwtColor() ) ) ;
            subline.setText( String.format( "r %.2f · θ %d° · %s", paint.getR(), Math.round( paint.getTheta() ),
                                            HueFamily.of( paint.getTheta() ).getDisplayName() ) ) ;
        }
        else {
            swatch .setIcon( SwatchIcon.circle( SWATCH, Color.GRAY ) ) ;
            subline.setText( "not in supply" ) ;
        }

        Color bg = selected ? UIManager.getColor( "List.selectionBackground" ) : list.getBackground() ;
        Color fg = selected ? UIManager.getColor( "List.selectionForeground" ) : list.getForeground() ;
        Color dim = selected ? fg : UIManager.getColor( "Label.disabledForeground" ) ;
        row.setBackground( bg ) ;
        name.setForeground( fg ) ;
        subline.setForeground( dim ) ;
        remove.setForeground( dim ) ;
        return row ;
    }
}

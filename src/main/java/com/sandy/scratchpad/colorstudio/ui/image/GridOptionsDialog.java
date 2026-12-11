package com.sandy.scratchpad.colorstudio.ui.image;

import com.sandy.scratchpad.colorstudio.ui.common.SwatchIcon ;

import javax.swing.BorderFactory ;
import javax.swing.JButton ;
import javax.swing.JColorChooser ;
import javax.swing.JComponent ;
import javax.swing.JDialog ;
import javax.swing.JLabel ;
import javax.swing.JPanel ;
import javax.swing.JSpinner ;
import javax.swing.KeyStroke ;
import javax.swing.SpinnerNumberModel ;
import javax.swing.SwingUtilities ;
import java.awt.BorderLayout ;
import java.awt.Color ;
import java.awt.Component ;
import java.awt.FlowLayout ;
import java.awt.GridBagConstraints ;
import java.awt.GridBagLayout ;
import java.awt.Insets ;
import java.awt.event.KeyEvent ;
import java.util.Locale ;
import java.util.function.Consumer ;

/**
 * Grid options…: how many columns and rows the grid splits the image into,
 * and the colour of its lines. Changes show on the image as they are made (if the grid is on);
 * OK keeps them, Cancel puts back what was there before.
 */
public final class GridOptionsDialog extends JDialog {

    private final Consumer<GridOptions> preview ;
    private final JSpinner columns, rows ;
    private final JButton  colorButton = new JButton() ;
    private Color          color ;
    private GridOptions    result ;

    private GridOptionsDialog( Component over, GridOptions current, Consumer<GridOptions> preview ) {
        super( SwingUtilities.getWindowAncestor( over ), "Grid options", ModalityType.APPLICATION_MODAL ) ;
        this.preview = preview ;
        this.color   = current.color() ;

        columns = spinner( current.columns() ) ;
        rows    = spinner( current.rows() ) ;
        showColor() ;
        colorButton.setToolTipText( "Choose the colour of the grid lines" ) ;
        colorButton.addActionListener( e -> chooseColor() ) ;

        JPanel form = new JPanel( new GridBagLayout() ) ;
        form.setBorder( BorderFactory.createEmptyBorder( 12, 14, 6, 14 ) ) ;
        row( form, 0, "Columns:",     columns,     "equal parts across the width" ) ;
        row( form, 1, "Rows:",        rows,        "equal parts down the height" ) ;
        row( form, 2, "Line colour:", colorButton, null ) ;

        JButton ok     = new JButton( "OK" ) ;
        JButton cancel = new JButton( "Cancel" ) ;
        ok.addActionListener( e -> {
            result = current() ;
            dispose() ;
        } ) ;
        cancel.addActionListener( e -> dispose() ) ;
        getRootPane().registerKeyboardAction( e -> dispose(), KeyStroke.getKeyStroke( KeyEvent.VK_ESCAPE, 0 ),
                                              JComponent.WHEN_IN_FOCUSED_WINDOW ) ;
        JPanel buttons = new JPanel( new FlowLayout( FlowLayout.RIGHT ) ) ;
        buttons.setBorder( BorderFactory.createEmptyBorder( 0, 8, 8, 8 ) ) ;
        buttons.add( cancel ) ;
        buttons.add( ok ) ;
        getRootPane().setDefaultButton( ok ) ;

        getContentPane().setLayout( new BorderLayout() ) ;
        getContentPane().add( form, BorderLayout.CENTER ) ;
        getContentPane().add( buttons, BorderLayout.SOUTH ) ;
        setResizable( false ) ;
        pack() ;
        setLocationRelativeTo( over ) ;
    }

    /**
     * Shows the dialog. {@code preview} is called with each change as it is
     * made, and finally with what is kept: the new options after OK, the
     * starting ones after Cancel.
     *
     * @return the options chosen, or null if cancelled
     */
    public static GridOptions show( Component over, GridOptions current, Consumer<GridOptions> preview ) {
        GridOptionsDialog d = new GridOptionsDialog( over, current, preview ) ;
        d.setVisible( true ) ;
        preview.accept( d.result != null ? d.result : current ) ;
        return d.result ;
    }

    private GridOptions current() {
        return new GridOptions( (Integer) columns.getValue(), (Integer) rows.getValue(), color ) ;
    }

    private JSpinner spinner( int value ) {
        JSpinner s = new JSpinner( new SpinnerNumberModel( value, GridOptions.MIN_CELLS, GridOptions.MAX_CELLS, 1 ) ) ;
        s.addChangeListener( e -> preview.accept( current() ) ) ;
        return s ;
    }

    private void chooseColor() {
        Color c = JColorChooser.showDialog( this, "Grid line colour", color ) ;
        if( c == null ) return ;
        color = c ;
        showColor() ;
        preview.accept( current() ) ;
    }

    private void showColor() {
        colorButton.setIcon( SwatchIcon.of( 14, color, true ) ) ;
        colorButton.setText( String.format( Locale.ROOT, "#%06X", color.getRGB() & 0xFFFFFF ) ) ;
    }

    private static void row( JPanel p, int y, String label, JComponent field, String hint ) {
        GridBagConstraints c = new GridBagConstraints() ;
        c.gridy  = y ;
        c.insets = new Insets( 4, 0, 4, 8 ) ;
        c.anchor = GridBagConstraints.LINE_START ;
        p.add( new JLabel( label ), c ) ;
        c.gridx = 1 ;
        c.fill  = GridBagConstraints.HORIZONTAL ;
        p.add( field, c ) ;
        if( hint != null ) {
            JLabel h = new JLabel( hint ) ;
            h.putClientProperty( com.formdev.flatlaf.FlatClientProperties.STYLE_CLASS, "small" ) ;
            h.setEnabled( false ) ;
            c.gridx = 2 ;
            c.fill  = GridBagConstraints.NONE ;
            p.add( h, c ) ;
        }
    }
}

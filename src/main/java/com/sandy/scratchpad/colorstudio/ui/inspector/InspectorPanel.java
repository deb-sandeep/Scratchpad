package com.sandy.scratchpad.colorstudio.ui.inspector;

import com.formdev.flatlaf.FlatClientProperties ;
import com.sandy.scratchpad.colorstudio.colorwheel.HueFamily ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.model.event.ModelEvent ;
import com.sandy.scratchpad.colorstudio.ui.StudioActions ;
import com.sandy.scratchpad.colorstudio.ui.common.PlaceholderBody ;
import com.sandy.scratchpad.colorstudio.ui.common.SectionPanel ;
import com.sandy.scratchpad.colorstudio.ui.common.SwatchIcon ;

import javax.swing.BorderFactory ;
import javax.swing.Box ;
import javax.swing.BoxLayout ;
import javax.swing.JButton ;
import javax.swing.JLabel ;
import javax.swing.JPanel ;
import java.awt.BorderLayout ;
import java.awt.CardLayout ;
import java.awt.GridLayout ;

/**
 * Column 1, below the colour space: details of the selected colour, laid
 * out in one wide row to suit that strip:
 * <pre>
 *  ( swatch ) Name           Hex      Family   L          [Add to palette]
 *             Supply paint   r        θ                   [Add to mix    ]
 * </pre>
 * The swatch shows the paint's true colour. Mix recipes are added in M4.
 */
public class InspectorPanel extends SectionPanel {

    private static final String EMPTY  = "empty" ;
    private static final String DETAIL = "detail" ;
    private static final int    SWATCH = 64 ;

    private final StudioModel model ;
    private final JButton     addToPalette ;
    private final JButton     addToMix ;
    private final CardLayout  cards = new CardLayout() ;
    private final JPanel      body  = new JPanel( cards ) ;

    private final JLabel swatch = new JLabel() ;
    private final JLabel name   = new JLabel() ;
    private final JLabel source = new JLabel() ;
    private final JLabel hex    = value() ;
    private final JLabel family = value() ;
    private final JLabel r      = value() ;
    private final JLabel theta  = value() ;
    private final JLabel light  = value() ;

    public InspectorPanel( StudioModel model, StudioActions actions ) {
        super( "Inspector" ) ;
        this.model = model ;

        // Shares the menu's action (enabled only for a colour not yet in the palette);
        // the button keeps its own short text and says "In palette" once added.
        addToPalette = new JButton( actions.get( StudioActions.Id.ADD_TO_PALETTE ) ) ;
        addToPalette.setHideActionText( true ) ;
        addToMix = new JButton( actions.get( StudioActions.Id.ADD_TO_MIX ) ) ;
        addToMix.setText( "Add to mix" ) ;

        body.add( new PlaceholderBody( "Select a colour on the wheel" ), EMPTY ) ;
        body.add( buildDetail(), DETAIL ) ;
        setBody( body ) ;

        show( model.getSelectedPaint().orElse( null ) ) ;
        model.addListener( e -> {
            if( e instanceof ModelEvent.SelectionChanged || e instanceof ModelEvent.SupplyLoaded ) {
                show( model.getSelectedPaint().orElse( null ) ) ;
            }
            else if( e instanceof ModelEvent.PaletteChanged ) {
                showMembership() ;
            }
        } ) ;
    }

    private JPanel buildDetail() {
        name  .putClientProperty( FlatClientProperties.STYLE_CLASS, "h3" ) ;
        source.putClientProperty( FlatClientProperties.STYLE_CLASS, "small" ) ;

        JPanel titles = new JPanel() ;
        titles.setLayout( new BoxLayout( titles, BoxLayout.Y_AXIS ) ) ;
        titles.add( Box.createVerticalGlue() ) ;
        titles.add( name ) ;
        titles.add( source ) ;
        titles.add( Box.createVerticalGlue() ) ;

        JPanel identity = new JPanel( new BorderLayout( 12, 0 ) ) ;
        identity.add( swatch, BorderLayout.WEST ) ;
        identity.add( titles, BorderLayout.CENTER ) ;

        JPanel grid = new JPanel( new GridLayout( 2, 3, 16, 8 ) ) ;
        grid.add( field( "Hex",            hex    ) ) ;
        grid.add( field( "Family",         family ) ) ;
        grid.add( field( "L (lightness)",  light  ) ) ;
        grid.add( field( "r (saturation)", r      ) ) ;
        grid.add( field( "θ (hue)",        theta  ) ) ;
        grid.add( new JPanel() ) ;

        JPanel buttons = new JPanel( new GridLayout( 2, 1, 0, 8 ) ) ;
        buttons.add( addToPalette ) ;
        buttons.add( addToMix ) ;

        // Each block keeps its preferred height, centred vertically in the strip
        JPanel row = new JPanel( new BorderLayout( 24, 0 ) ) ;
        row.add( top( identity ), BorderLayout.WEST ) ;
        row.add( top( grid ),     BorderLayout.CENTER ) ;
        row.add( top( buttons ),  BorderLayout.EAST ) ;

        JPanel detail = new JPanel( new BorderLayout() ) ;
        detail.setBorder( BorderFactory.createEmptyBorder( 12, 12, 12, 12 ) ) ;
        detail.add( row, BorderLayout.NORTH ) ;
        return detail ;
    }

    /** Wraps a block so it keeps its preferred height at the top of its cell. */
    private static JPanel top( JPanel block ) {
        JPanel p = new JPanel( new BorderLayout() ) ;
        p.add( block, BorderLayout.NORTH ) ;
        return p ;
    }

    private void show( PaletteColor c ) {
        if( c == null ) {
            cards.show( body, EMPTY ) ;
            return ;
        }
        swatch.setIcon( SwatchIcon.circle( SWATCH, c.getRgb().toAwtColor() ) ) ;
        name  .setText( c.getName() ) ;
        source.setText( "Supply paint" ) ;
        hex   .setText( c.getRgb().toHex() ) ;
        family.setText( HueFamily.of( c.getTheta() ).getDisplayName() ) ;
        r     .setText( String.format( "%.2f", c.getR() ) ) ;
        theta .setText( String.format( "%d°", Math.round( c.getTheta() ) ) ) ;
        light .setText( String.format( "%.2f", c.getLightness() ) ) ;
        showMembership() ;
        cards.show( body, DETAIL ) ;
    }

    private void showMembership() {
        boolean in = model.isInPalette( model.getSelection() ) ;
        addToPalette.setText( in ? "In palette" : "Add to palette" ) ;
        addToPalette.setToolTipText( in ? "Already in the custom palette" : "Add to the custom palette" ) ;
    }

    private static JPanel field( String caption, JLabel value ) {
        JLabel cap = new JLabel( caption ) ;
        cap.putClientProperty( FlatClientProperties.STYLE_CLASS, "small" ) ;
        JPanel p = new JPanel( new GridLayout( 2, 1 ) ) ;
        p.add( cap ) ;
        p.add( value ) ;
        return p ;
    }

    private static JLabel value() {
        JLabel l = new JLabel() ;
        l.putClientProperty( FlatClientProperties.STYLE_CLASS, "monospaced" ) ;
        return l ;
    }
}

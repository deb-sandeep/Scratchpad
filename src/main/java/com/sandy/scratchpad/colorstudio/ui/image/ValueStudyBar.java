package com.sandy.scratchpad.colorstudio.ui.image;

import com.formdev.flatlaf.FlatClientProperties ;
import com.sandy.scratchpad.colorstudio.image.filter.ValueStudy ;
import com.sandy.scratchpad.colorstudio.ui.common.SwatchIcon ;

import javax.swing.BorderFactory ;
import javax.swing.Box ;
import javax.swing.BoxLayout ;
import javax.swing.ButtonGroup ;
import javax.swing.JComponent ;
import javax.swing.JLabel ;
import javax.swing.JPanel ;
import javax.swing.JSeparator ;
import javax.swing.JToggleButton ;
import javax.swing.SwingConstants ;
import javax.swing.UIManager ;
import java.awt.Color ;
import java.awt.Component ;
import java.awt.Dimension ;
import java.util.List ;
import java.util.Locale ;
import java.util.prefs.Preferences ;

/**
 * The value study's settings, shown as a secondary toolbar under the image
 * header while the study is on. The study shows the image split into a few
 * value groups (3 by default: dark, midtone, light), each drawn flat in the
 * median colour of its pixels; the Value view toggle draws them in greys.
 * It is a view, not a tool, so it works with any tool (e.g. Pick).
 *
 * The bar picks the number of groups and shows each group's colour and
 * share of the image. The swatches are toggles (any number at once): the
 * chosen groups are outlined on the image. Whether the study is on and its number of values are
 * part of the session; the last number used is also remembered as an app
 * preference, for turning the study on in a new session.
 */
public class ValueStudyBar {

    public static final int MIN_LEVELS = 2, MAX_LEVELS = 9, DEFAULT_LEVELS = 3 ;
    private static final String PREF_LEVELS = "valueStudyLevels" ;

    private final Preferences prefs ;
    private final Runnable    onChange ;
    private int               levels ;

    private JPanel bar ;
    private JPanel swatches ;
    private final java.util.List<JToggleButton> buttons = new java.util.ArrayList<>() ;

    private List<ValueStudy.Group>       shownGroups ;            // what the swatches show; null while working
    private final java.util.Set<Integer> selected = new java.util.TreeSet<>() ;   // indices into shownGroups
    private Runnable                     onSelection = () -> {} ;
    private boolean                      working ;                // showing "…" while a study is made

    /**
     * @param prefs    where the number of groups is remembered
     * @param onChange called on the EDT when the number of groups changes
     */
    public ValueStudyBar( Preferences prefs, Runnable onChange ) {
        this.prefs    = prefs ;
        this.onChange = onChange ;
        this.levels   = Math.max( MIN_LEVELS, Math.min( MAX_LEVELS, prefs.getInt( PREF_LEVELS, DEFAULT_LEVELS ) ) ) ;
    }

    /** How many value groups to split the image into. */
    public int levels() {
        return levels ;
    }

    private static List<String> groupNames( int n ) {
        return ValueStudy.groupNames( n ) ;
    }

    // ---------------- The bar ----------------

    public JComponent component() {
        if( bar == null ) bar = buildBar() ;
        return bar ;
    }

    /** Called when the chosen swatches change (including when a new study clears them). */
    public void setSelectionListener( Runnable l ) {
        onSelection = l ;
    }

    /** The chosen groups, as indices into the study's groups (darkest first). */
    public java.util.Set<Integer> selectedGroups() {
        return java.util.Collections.unmodifiableSet( new java.util.TreeSet<>( selected ) ) ;
    }

    /**
     * Shows the groups of the study on screen; null while it is being made.
     * The same groups again (e.g. the study redrawn in greys) keep the
     * chosen swatches; different ones clear them.
     */
    public void showGroups( List<ValueStudy.Group> groups ) {
        component() ;
        if( groups == null ) {          // working: keep the groups and choice, they may well come back the same
            if( working ) return ;
            working = true ;
            swatches.removeAll() ;
            JLabel l = small( "…" ) ;
            l.setToolTipText( "Working out the value study" ) ;
            l.setForeground( UIManager.getColor( "Label.disabledForeground" ) ) ;
            swatches.add( l ) ;
            swatches.revalidate() ;
            swatches.repaint() ;
            return ;
        }
        boolean same = groups.equals( shownGroups ) ;
        if( same && !working ) return ;
        working = false ;
        boolean cleared = !same && !selected.isEmpty() ;
        if( !same ) {
            shownGroups = groups ;
            selected.clear() ;
        }
        swatches.removeAll() ;
        {
            List<String> names = groupNames( groups.size() ) ;
            for( int i = groups.size() - 1; i >= 0; i-- ) {   // lightest at the top
                ValueStudy.Group g = groups.get( i ) ;
                final int index = i ;
                JToggleButton l = new JToggleButton( Math.round( g.share() * 100 ) + "%" ) ;
                l.putClientProperty( FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON ) ;
                l.putClientProperty( FlatClientProperties.STYLE_CLASS, "small" ) ;
                l.setFocusable( false ) ;
                l.setMargin( new java.awt.Insets( 2, 3, 2, 3 ) ) ;
                l.setIcon( SwatchIcon.of( 14, new Color( g.rgb() ), true ) ) ;
                l.setIconTextGap( 4 ) ;
                l.setHorizontalAlignment( SwingConstants.LEFT ) ;
                l.setToolTipText( String.format( Locale.ROOT,
                        "<html><b>%s</b><br>Median colour #%06X · L %.2f<br>Lightness %.2f – %.2f · %.1f%% of the image"
                        + "<br><i>Click to outline where it is on the image (several can be on)</i></html>",
                        names.get( i ), g.rgb() & 0xFFFFFF, g.lightness(), g.fromL(), g.toL(), g.share() * 100 ) ) ;
                l.setSelected( selected.contains( i ) ) ;
                l.addActionListener( e -> {
                    if( l.isSelected() ) selected.add( index ) ;
                    else selected.remove( index ) ;
                    onSelection.run() ;
                } ) ;
                if( i < groups.size() - 1 ) swatches.add( Box.createVerticalStrut( 2 ) ) ;
                l.setAlignmentX( Component.LEFT_ALIGNMENT ) ;
                l.setMaximumSize( new Dimension( Integer.MAX_VALUE, l.getPreferredSize().height ) ) ;
                swatches.add( l ) ;
            }
        }
        swatches.revalidate() ;
        swatches.repaint() ;
        if( cleared ) onSelection.run() ;
    }

    /**
     * A narrow column: "Values", the 2–9 buttons in a two-column grid (to
     * save height), then the groups' swatches, lightest at the top like a
     * value scale.
     */
    private JPanel buildBar() {
        JPanel p = new JPanel() ;
        p.setLayout( new BoxLayout( p, BoxLayout.Y_AXIS ) ) ;
        p.setBorder( BorderFactory.createEmptyBorder( 6, 6, 6, 6 ) ) ;
        JLabel title = small( "Values" ) ;
        title.setAlignmentX( Component.CENTER_ALIGNMENT ) ;
        p.add( title ) ;
        p.add( Box.createVerticalStrut( 4 ) ) ;
        JPanel grid = new JPanel( new java.awt.GridLayout( 0, 2, 2, 2 ) ) ;
        grid.setOpaque( false ) ;
        grid.setAlignmentX( Component.CENTER_ALIGNMENT ) ;
        ButtonGroup group = new ButtonGroup() ;
        for( int n = MIN_LEVELS; n <= MAX_LEVELS; n++ ) {
            final int count = n ;
            JToggleButton b = new JToggleButton( String.valueOf( n ), n == levels ) ;
            b.putClientProperty( FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON ) ;
            b.putClientProperty( FlatClientProperties.STYLE_CLASS, "small" ) ;
            b.setFocusable( false ) ;
            b.setMargin( new java.awt.Insets( 1, 5, 1, 5 ) ) ;
            b.setToolTipText( count + " values: " + String.join( ", ", groupNames( count ) ).toLowerCase( Locale.ROOT ) ) ;
            b.addActionListener( e -> chooseLevels( count ) ) ;
            group.add( b ) ;
            buttons.add( b ) ;
            grid.add( b ) ;
        }
        grid.setMaximumSize( grid.getPreferredSize() ) ;
        p.add( grid ) ;
        p.add( Box.createVerticalStrut( 8 ) ) ;
        JSeparator sep = new JSeparator( SwingConstants.HORIZONTAL ) ;
        sep.setMaximumSize( new Dimension( Integer.MAX_VALUE, 2 ) ) ;
        p.add( sep ) ;
        p.add( Box.createVerticalStrut( 8 ) ) ;
        swatches = new JPanel() ;
        swatches.setOpaque( false ) ;
        swatches.setLayout( new BoxLayout( swatches, BoxLayout.Y_AXIS ) ) ;
        swatches.setAlignmentX( Component.CENTER_ALIGNMENT ) ;
        p.add( swatches ) ;
        p.add( Box.createVerticalGlue() ) ;
        return p ;
    }

    /** The user picked a number of values. */
    private void chooseLevels( int n ) {
        if( n == levels ) return ;
        levels = n ;
        prefs.putInt( PREF_LEVELS, n ) ;
        onChange.run() ;
    }

    /**
     * Shows this number of values as chosen (e.g. from a session), without
     * calling back. It also becomes the number used the next time the study
     * is turned on.
     */
    public void setLevels( int n ) {
        n = Math.max( MIN_LEVELS, Math.min( MAX_LEVELS, n ) ) ;
        if( n == levels ) return ;
        levels = n ;
        prefs.putInt( PREF_LEVELS, n ) ;
        for( JToggleButton b : buttons ) b.setSelected( b.getText().equals( String.valueOf( n ) ) ) ;
    }

    private static JLabel small( String text ) {
        JLabel l = new JLabel( text ) ;
        l.putClientProperty( FlatClientProperties.STYLE_CLASS, "small" ) ;
        return l ;
    }
}

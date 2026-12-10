package com.sandy.scratchpad.colorstudio.ui;

import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.model.event.ModelEvent ;
import com.sandy.scratchpad.colorstudio.ui.image.ImagePanel ;
import com.sandy.scratchpad.colorstudio.ui.inspector.InspectorPanel ;
import com.sandy.scratchpad.colorstudio.ui.mixing.MixSearchRunner ;
import com.sandy.scratchpad.colorstudio.ui.mixing.MixingPanel ;
import com.sandy.scratchpad.colorstudio.ui.palette.PaletteListPanel ;
import com.sandy.scratchpad.colorstudio.ui.theme.ThemeManager ;
import com.sandy.scratchpad.colorstudio.ui.wheel.ColourSpacePanel ;

import javax.swing.BorderFactory ;
import javax.swing.JComponent ;
import javax.swing.JFrame ;
import javax.swing.JOptionPane ;
import javax.swing.JPanel ;
import javax.swing.JSplitPane ;
import javax.swing.SwingUtilities ;
import javax.swing.Timer ;
import java.awt.BorderLayout ;
import java.awt.Dimension ;
import java.awt.GraphicsEnvironment ;
import java.awt.Rectangle ;
import java.awt.event.ComponentAdapter ;
import java.awt.event.ComponentEvent ;
import java.awt.event.WindowAdapter ;
import java.awt.event.WindowEvent ;

/**
 * The main window: menu bar, toolbar, three resizable columns, status bar.
 *
 * <pre>
 *  ┌──────────────┬────────────┬───────────┐
 *  │              │ Image      │           │
 *  │ Colour space │            │           │
 *  │              ├────────────┤  Custom   │
 *  ├──────────────┤ Mixing     │  palette  │
 *  │ Inspector    │            │           │
 *  └──────────────┴────────────┴───────────┘
 *     ~40%            ~35%        320 px
 * </pre>
 *
 * The frame only assembles panels; it holds no application state.
 */
public class StudioFrame extends JFrame implements StudioActions.Host {

    public static final String APP_NAME = "Color Studio" ;

    private static final int    DEFAULT_WIDTH   = 1440 ;
    private static final int    DEFAULT_HEIGHT  = 1040 ;
    private static final double COL1_FRACTION   = 0.40 ;
    private static final int    COL3_WIDTH      = 320 ;
    private static final int    INSPECTOR_HEIGHT = 150 ;

    private final JSplitPane outerSplit ;   // column 1 | (columns 2 + 3)
    private final JSplitPane innerSplit ;   // column 2 | column 3 (custom palette)
    private final JSplitPane col1Split ;    // colour space / inspector
    private final JSplitPane col2Split ;    // image / mixing

    private final PaletteDocument paletteDoc ;

    public StudioFrame( StudioModel model, ThemeManager themes ) {
        super( APP_NAME ) ;

        paletteDoc = new PaletteDocument( model, this ) ;
        MixSearchRunner search  = new MixSearchRunner( model ) ;
        StudioActions   actions = new StudioActions( model, themes, this, search ) ;

        col1Split  = vertical( new ColourSpacePanel( model, actions ), new InspectorPanel( model, actions ), 1.0 ) ;   // inspector keeps its height
        col2Split  = vertical( new ImagePanel(), new MixingPanel( model, search ), 0.55 ) ;
        innerSplit = horizontal( col2Split, new PaletteListPanel( model ), 1.0 ) ;   // column 3 keeps its width on resize
        outerSplit = horizontal( col1Split, innerSplit, 0.5 ) ;

        JPanel body = new JPanel( new BorderLayout() ) ;
        body.setBorder( BorderFactory.createEmptyBorder( 8, 8, 8, 8 ) ) ;
        body.add( outerSplit, BorderLayout.CENTER ) ;

        JPanel content = new JPanel( new BorderLayout() ) ;
        content.add( new StudioToolBar( actions ), BorderLayout.NORTH ) ;
        content.add( body, BorderLayout.CENTER ) ;
        content.add( new StatusBar( model ), BorderLayout.SOUTH ) ;

        setJMenuBar( new StudioMenuBar( actions ) ) ;
        setContentPane( content ) ;

        showDocument( model.getPaletteName(), model.isPaletteDirty() ) ;
        model.addListener( e -> {
            if( e instanceof ModelEvent.PaletteDocumentChanged d ) showDocument( d.name(), d.dirty() ) ;
        } ) ;

        setDefaultCloseOperation( DO_NOTHING_ON_CLOSE ) ;
        addWindowListener( new WindowAdapter() {
            @Override
            public void windowClosing( WindowEvent e ) {
                requestExit() ;
            }
        } ) ;
    }

    /**
     * Opens the window maximized, then sets the default column widths.
     * Un-maximizing restores a centred 1440 × 1040 window (or smaller, to fit).
     */
    public void showWindow() {
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds() ;
        setSize( Math.min( DEFAULT_WIDTH, screen.width ), Math.min( DEFAULT_HEIGHT, screen.height ) ) ;
        setMinimumSize( new Dimension( 900, 600 ) ) ;
        setLocationRelativeTo( null ) ;
        setExtendedState( getExtendedState() | MAXIMIZED_BOTH ) ;

        // Divider positions need real sizes, which exist only after layout.
        // The maximize can land after the first layout (it does on macOS),
        // so re-apply the defaults on any resize during the first second.
        ComponentAdapter initialSizer = new ComponentAdapter() {
            @Override
            public void componentResized( ComponentEvent e ) {
                SwingUtilities.invokeLater( StudioFrame.this::applyDefaultColumnWidths ) ;
            }
        } ;
        addComponentListener( initialSizer ) ;
        Timer stop = new Timer( 1000, e -> removeComponentListener( initialSizer ) ) ;
        stop.setRepeats( false ) ;
        stop.start() ;

        setVisible( true ) ;
        SwingUtilities.invokeLater( this::applyDefaultColumnWidths ) ;
    }

    // ---------------- StudioActions.Host ----------------

    @Override public void newPalette()    { paletteDoc.newPalette() ; }
    @Override public void openPalette()   { paletteDoc.open() ;       }
    @Override public void savePalette()   { paletteDoc.save() ;       }
    @Override public void savePaletteAs() { paletteDoc.saveAs() ;     }

    /** Closes the app, first offering to save unsaved palette changes. */
    @Override
    public void requestExit() {
        if( !paletteDoc.confirmDiscard() ) return ;
        dispose() ;
        System.exit( 0 ) ;
    }

    @Override
    public void showAbout() {
        JOptionPane.showMessageDialog( this,
                APP_NAME + "\nAnalyse and optimise a painter's palette.",
                "About " + APP_NAME, JOptionPane.INFORMATION_MESSAGE ) ;
    }

    // ---------------- Layout ----------------

    /** Window title shows the palette name and an unsaved marker; macOS also marks the close button. */
    private void showDocument( String paletteName, boolean dirty ) {
        setTitle( APP_NAME + " — " + paletteName + ( dirty ? " · unsaved" : "" ) ) ;
        getRootPane().putClientProperty( "Window.documentModified", dirty ) ;
    }

    private void applyDefaultColumnWidths() {
        // Lay out after each step, so the next split sees its final size
        outerSplit.setDividerLocation( (int)( outerSplit.getWidth() * COL1_FRACTION ) ) ;
        outerSplit.validate() ;

        int innerWidth = innerSplit.getWidth() ;
        innerSplit.setDividerLocation( Math.max( 200, innerWidth - COL3_WIDTH - innerSplit.getDividerSize() ) ) ;
        innerSplit.validate() ;

        col1Split.setDividerLocation( Math.max( 200, col1Split.getHeight() - INSPECTOR_HEIGHT - col1Split.getDividerSize() ) ) ;
        col2Split.setDividerLocation( 0.55 ) ;
    }

    private static JSplitPane horizontal( JComponent left, JComponent right, double resizeWeight ) {
        return split( JSplitPane.HORIZONTAL_SPLIT, left, right, resizeWeight ) ;
    }

    private static JSplitPane vertical( JComponent top, JComponent bottom, double resizeWeight ) {
        return split( JSplitPane.VERTICAL_SPLIT, top, bottom, resizeWeight ) ;
    }

    private static JSplitPane split( int orientation, JComponent a, JComponent b, double resizeWeight ) {
        JSplitPane sp = new JSplitPane( orientation, true, a, b ) ;
        sp.setResizeWeight( resizeWeight ) ;
        sp.setBorder( null ) ;
        sp.setDividerSize( 8 ) ;
        return sp ;
    }
}

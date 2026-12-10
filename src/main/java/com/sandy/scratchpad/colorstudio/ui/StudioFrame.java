package com.sandy.scratchpad.colorstudio.ui;

import com.sandy.scratchpad.colorstudio.io.SessionFile ;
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
public class StudioFrame extends JFrame implements StudioActions.Host, SessionDocument.Shell {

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
    private final SessionDocument sessionDoc ;
    private final StudioModel     model ;
    private       StudioToolBar   toolBar ;
    private final ThemeManager    themes ;
    private       ImagePanel      imagePanel ;

    /** Panel sizes from the last session opened; used in place of the defaults while the window settles. */
    private SessionFile.Layout sessionLayout ;

    public StudioFrame( StudioModel model, ThemeManager themes ) {
        super( APP_NAME ) ;

        this.model  = model ;
        this.themes = themes ;
        paletteDoc = new PaletteDocument( model, this ) ;
        sessionDoc = new SessionDocument( model, paletteDoc, this ) ;
        sessionDoc.setShell( this ) ;
        MixSearchRunner search  = new MixSearchRunner( model ) ;
        StudioActions   actions = new StudioActions( model, themes, this, search ) ;

        col1Split  = vertical( new ColourSpacePanel( model, actions ), new InspectorPanel( model, actions ), 1.0 ) ;   // inspector keeps its height
        imagePanel = new ImagePanel( model ) ;
        col2Split  = vertical( imagePanel, new MixingPanel( model, search ), 0.55 ) ;
        innerSplit = horizontal( col2Split, new PaletteListPanel( model ), 1.0 ) ;   // column 3 keeps its width on resize
        outerSplit = horizontal( col1Split, innerSplit, 0.5 ) ;

        JPanel body = new JPanel( new BorderLayout() ) ;
        body.setBorder( BorderFactory.createEmptyBorder( 8, 8, 8, 8 ) ) ;
        body.add( outerSplit, BorderLayout.CENTER ) ;

        JPanel content = new JPanel( new BorderLayout() ) ;
        toolBar = new StudioToolBar( actions ) ;
        content.add( toolBar, BorderLayout.NORTH ) ;
        content.add( body, BorderLayout.CENTER ) ;
        content.add( new StatusBar( model ), BorderLayout.SOUTH ) ;

        setJMenuBar( new StudioMenuBar( actions, imagePanel.buildMenu() ) ) ;
        setContentPane( content ) ;

        showDocument() ;
        model.addListener( e -> {
            if( e instanceof ModelEvent.PaletteDocumentChanged ) showDocument() ;
        } ) ;
        sessionDoc.addListener( this::showDocument ) ;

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
                SwingUtilities.invokeLater( StudioFrame.this::sizeColumns ) ;
            }
        } ;
        addComponentListener( initialSizer ) ;
        Timer stop = new Timer( 1000, e -> removeComponentListener( initialSizer ) ) ;
        stop.setRepeats( false ) ;
        stop.start() ;

        setVisible( true ) ;
        SwingUtilities.invokeLater( this::sizeColumns ) ;
    }

    // ---------------- StudioActions.Host ----------------

    @Override public void newPalette()    { paletteDoc.newPalette() ; }
    @Override public void openPalette()   { paletteDoc.open() ;       }
    @Override public void savePalette()   { paletteDoc.save() ;       }
    @Override public void savePaletteAs() { paletteDoc.saveAs() ;     }
    @Override public void openSession()   { sessionDoc.open() ;       }
    @Override public void saveSession()   { sessionDoc.save() ;       }
    @Override public void saveSessionAs() { sessionDoc.saveAs() ;     }

    /** At launch: reopens the session that was open last, if there was one. */
    public void reopenLastSession() {
        sessionDoc.reopenLast() ;
    }

    // ---------------- SessionDocument.Shell ----------------

    @Override
    public SessionFile.Layout captureLayout() {
        double col1  = outerSplit.getWidth()  > 0 ? (double) outerSplit.getDividerLocation() / outerSplit.getWidth() : COL1_FRACTION ;
        int    col3  = innerSplit.getWidth() - innerSplit.getDividerLocation() - innerSplit.getDividerSize() ;
        int    insp  = col1Split.getHeight() - col1Split.getDividerLocation() - col1Split.getDividerSize() ;
        double image = col2Split.getHeight() > 0 ? (double) col2Split.getDividerLocation() / col2Split.getHeight() : 0.55 ;
        double[] view = imagePanel.captureView() ;
        return view == null ? new SessionFile.Layout( themes.getTheme().name(), col1, col3, insp, image )
                            : new SessionFile.Layout( themes.getTheme().name(), col1, col3, insp, image, view[0], view[1], view[2] ) ;
    }

    @Override
    public void applyLayout( SessionFile.Layout l ) {
        try {
            themes.setTheme( ThemeManager.Theme.valueOf( l.theme() ) ) ;
        }
        catch( IllegalArgumentException | NullPointerException ignored ) {
            // unknown theme: keep the current one
        }
        sessionLayout = l ;
        SwingUtilities.invokeLater( this::sizeColumns ) ;
        if( l.imageZoom() != null ) imagePanel.applyView( l.imageZoom(), l.imageCentreX(), l.imageCentreY() ) ;
    }

    /** For tests and tools: the session's open/save handling. */
    public SessionDocument getSessionDocument() {
        return sessionDoc ;
    }

    /** Closes the app, first offering to save unsaved session and palette changes. */
    @Override
    public void requestExit() {
        if( !sessionDoc.confirmDiscard() ) return ;   // saving the session may save the palette too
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

    /**
     * The title shows the session and the palette, each marked when unsaved;
     * the toolbar shows the session; macOS marks the close button if either is unsaved.
     */
    private void showDocument() {
        boolean paletteDirty = model.isPaletteDirty() ;
        boolean sessionDirty = sessionDoc.isDirty() ;
        setTitle( APP_NAME + " — " + sessionDoc.getName() + ( sessionDirty ? " (unsaved)" : "" )
                  + " · palette " + model.getPaletteName() + ( paletteDirty ? " (unsaved)" : "" ) ) ;
        getRootPane().putClientProperty( "Window.documentModified", paletteDirty || sessionDirty ) ;
        if( toolBar != null ) toolBar.setSessionName( sessionDoc.getName(), sessionDirty ) ;
    }

    /** The session's panel sizes if one was opened, else the defaults. */
    private void sizeColumns() {
        if( sessionLayout == null ) {
            applyDefaultColumnWidths() ;
            return ;
        }
        SessionFile.Layout l = sessionLayout ;
        double col1 = l.column1Fraction() > 0.1 && l.column1Fraction() < 0.9 ? l.column1Fraction() : COL1_FRACTION ;
        outerSplit.setDividerLocation( (int)( outerSplit.getWidth() * col1 ) ) ;
        outerSplit.validate() ;

        int col3 = l.column3Width() >= 120 ? l.column3Width() : COL3_WIDTH ;
        innerSplit.setDividerLocation( Math.max( 200, innerSplit.getWidth() - col3 - innerSplit.getDividerSize() ) ) ;
        innerSplit.validate() ;

        int insp = l.inspectorHeight() >= 60 ? l.inspectorHeight() : INSPECTOR_HEIGHT ;
        col1Split.setDividerLocation( Math.max( 200, col1Split.getHeight() - insp - col1Split.getDividerSize() ) ) ;
        col2Split.setDividerLocation( l.imageFraction() > 0.05 && l.imageFraction() < 0.95 ? l.imageFraction() : 0.55 ) ;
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

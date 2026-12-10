package com.sandy.scratchpad.colorstudio.ui.image;

import com.sandy.scratchpad.colorstudio.ui.common.Icons ;
import com.sandy.scratchpad.colorstudio.ui.common.Icons.Glyph ;
import com.formdev.flatlaf.FlatClientProperties ;
import com.sandy.scratchpad.colorstudio.image.ImageDocument ;
import com.sandy.scratchpad.colorstudio.model.ImageState ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.model.event.ModelEvent ;
import com.sandy.scratchpad.colorstudio.ui.StudioFrame ;
import com.sandy.scratchpad.colorstudio.ui.common.SectionPanel ;
import com.sandy.scratchpad.colorstudio.ui.image.tools.CanvasTool ;
import com.sandy.scratchpad.colorstudio.ui.image.tools.EyedropperTool ;
import com.sandy.scratchpad.colorstudio.ui.image.tools.PanTool ;
import com.sandy.scratchpad.colorstudio.ui.image.tools.ZoomTool ;

import javax.imageio.ImageIO ;
import javax.swing.AbstractAction ;
import javax.swing.Action ;
import javax.swing.BorderFactory ;
import javax.swing.Box ;
import javax.swing.BoxLayout ;
import javax.swing.ButtonGroup ;
import javax.swing.JButton ;
import javax.swing.JCheckBoxMenuItem ;
import javax.swing.JComponent ;
import javax.swing.JFileChooser ;
import javax.swing.JLabel ;
import javax.swing.JMenu ;
import javax.swing.JOptionPane ;
import javax.swing.JPanel ;
import javax.swing.JRadioButtonMenuItem ;
import javax.swing.JScrollPane ;
import javax.swing.JToggleButton ;
import javax.swing.KeyStroke ;
import javax.swing.SwingConstants ;
import javax.swing.SwingWorker ;
import javax.swing.TransferHandler ;
import javax.swing.UIManager ;
import javax.swing.filechooser.FileNameExtensionFilter ;
import java.awt.BorderLayout ;
import java.awt.CardLayout ;
import java.awt.Component ;
import java.awt.Dimension ;
import java.awt.GridBagLayout ;
import java.awt.Toolkit ;
import java.awt.datatransfer.DataFlavor ;
import java.awt.event.ActionEvent ;
import java.awt.event.ComponentAdapter ;
import java.awt.event.ComponentEvent ;
import java.awt.event.InputEvent ;
import java.awt.event.KeyEvent ;
import java.awt.image.BufferedImage ;
import java.io.File ;
import java.io.IOException ;
import java.util.List ;
import java.util.Locale ;
import java.util.prefs.Preferences ;

/**
 * Column 2, top: the reference image. A tool rail (Pan, Zoom, Pick and the
 * Value view), the image in a scroll pane, and the sample readout. Loads
 * images in the background, from Open image…, a dropped file or a session.
 *
 * Its commands also make up the Image menu ({@link #buildMenu()}).
 */
public class ImagePanel extends SectionPanel {

    private static final String PREF_LAST_DIR = "imageDir" ;

    private static final String CARD_EMPTY   = "empty" ;
    private static final String CARD_LOADING = "loading" ;
    private static final String CARD_IMAGE   = "image" ;

    private final StudioModel model ;
    private final Preferences prefs = Preferences.userNodeForPackage( ImagePanel.class ) ;

    private final ImageCanvas canvas = new ImageCanvas() ;
    private final JScrollPane scroll = new JScrollPane( canvas ) ;
    private final CardLayout  cards  = new CardLayout() ;
    private final JPanel      body   = new JPanel( cards ) ;
    private final JLabel      loadingLabel = new JLabel( "", SwingConstants.CENTER ) ;
    private final JLabel      zoomLabel    = new JLabel( "—" ) ;

    private final CanvasTool pan, zoom, pick ;

    private final Action openAction, closeAction, valueAction, matchAction ;
    private final Action zoomInAction, zoomOutAction, fitAction ;
    private final Action panAction, zoomToolAction, pickAction ;

    private SwingWorker<ImageDocument, Void>  loader ;
    private File                              loading ;
    private SwingWorker<BufferedImage, Void>  valueWorker ;

    /** Zoom and centre to show once the image has loaded (from a session); zoom 0 = fit. */
    private double[] pendingView ;

    public ImagePanel( StudioModel model ) {
        super( "Image" ) ;
        this.model = model ;

        pan  = new PanTool() ;
        zoom = new ZoomTool() ;
        pick = new EyedropperTool( model ) ;

        int menu = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() ;
        openAction    = action( "Open image…",  KeyStroke.getKeyStroke( KeyEvent.VK_I, menu | InputEvent.SHIFT_DOWN_MASK ),
                                "Open a reference photo (or drop an image file on this panel)", this::chooseImage ) ;
        closeAction   = action( "Close image",  null, "Take the image out of the session", model::clearImage ) ;
        valueAction   = action( "Value view",   null, "Show the image in greys of the same lightness; samples keep their colour",
                                () -> model.setValueView( !model.getImageState().map( ImageState::valueView ).orElse( false ) ) ) ;
        matchAction   = action( "Match sample", null, "Make the sampled colour the target and find a mix for it", model::matchSample ) ;
        zoomInAction  = action( "Zoom in",      KeyStroke.getKeyStroke( KeyEvent.VK_EQUALS, menu ), null, () -> canvas.zoomStep( +1 ) ) ;
        zoomOutAction = action( "Zoom out",     KeyStroke.getKeyStroke( KeyEvent.VK_MINUS, menu ),  null, () -> canvas.zoomStep( -1 ) ) ;
        fitAction     = action( "Fit",          KeyStroke.getKeyStroke( KeyEvent.VK_0, menu ),      "Fit the whole image in the view", canvas::fitToView ) ;
        panAction      = toolAction( pan ) ;
        zoomToolAction = toolAction( zoom ) ;
        pickAction     = toolAction( pick ) ;
        valueAction.putValue( Action.SELECTED_KEY, false ) ;

        // Header: zoom controls, then open / close
        zoomLabel.putClientProperty( FlatClientProperties.STYLE_CLASS, "small" ) ;
        zoomLabel.setPreferredSize( new Dimension( 44, zoomLabel.getPreferredSize().height ) ) ;
        zoomLabel.setHorizontalAlignment( SwingConstants.CENTER ) ;
        Icons.withIcon( openAction,     Glyph.OPEN_IMAGE ) ;
        Icons.withIcon( closeAction,    Glyph.CLOSE ) ;
        Icons.withIcon( valueAction,    Glyph.VALUE ) ;
        Icons.withIcon( matchAction,    Glyph.TARGET ) ;
        Icons.withIcon( zoomInAction,   Glyph.ZOOM_IN ) ;
        Icons.withIcon( zoomOutAction,  Glyph.ZOOM_OUT ) ;
        Icons.withIcon( fitAction,      Glyph.FIT ) ;
        Icons.withIcon( panAction,      Glyph.PAN ) ;
        Icons.withIcon( zoomToolAction, Glyph.SEARCH ) ;
        Icons.withIcon( pickAction,     Glyph.EYEDROPPER ) ;

        addHeaderControl( small( zoomOutAction, Glyph.ZOOM_OUT ) ) ;
        addHeaderControl( zoomLabel ) ;
        addHeaderControl( small( zoomInAction, Glyph.ZOOM_IN ) ) ;
        addHeaderControl( small( fitAction, Glyph.FIT ) ) ;
        addHeaderControl( new JLabel( " " ) ) ;
        addHeaderControl( small( openAction, Glyph.OPEN_IMAGE ) ) ;
        addHeaderControl( small( closeAction, Glyph.CLOSE ) ) ;

        body.add( emptyCard(), CARD_EMPTY ) ;
        loadingLabel.setForeground( UIManager.getColor( "Label.disabledForeground" ) ) ;
        body.add( loadingLabel, CARD_LOADING ) ;
        body.add( imageCard(), CARD_IMAGE ) ;
        setBody( body ) ;

        setTransferHandler( new FileDrop() ) ;
        canvas.setTransferHandler( getTransferHandler() ) ;
        canvas.addZoomListener( z -> zoomLabel.setText( Math.round( z * 100 ) + "%" ) ) ;
        scroll.getViewport().addComponentListener( new ComponentAdapter() {
            @Override
            public void componentResized( ComponentEvent e ) {
                canvas.viewResized() ;
            }
        } ) ;

        selectTool( pick ) ;
        showState( model.getImageState().orElse( null ), model.getImageDocument().orElse( null ) ) ;
        model.addListener( e -> {
            if( e instanceof ModelEvent.ImageChanged c ) showState( c.state(), c.document() ) ;
            else if( e instanceof ModelEvent.ImageSampleChanged s ) {
                canvas.setSample( s.sample() ) ;
                matchAction.setEnabled( s.sample() != null ) ;
            }
        } ) ;
        matchAction.setEnabled( model.getImageSample().isPresent() ) ;
    }

    /** The Image menu: the same commands as the panel. */
    public JMenu buildMenu() {
        JMenu m = new JMenu( "Image" ) ;
        m.add( openAction ) ;
        m.add( closeAction ) ;
        m.addSeparator() ;
        ButtonGroup tools = new ButtonGroup() ;
        for( Action a : List.of( panAction, zoomToolAction, pickAction ) ) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem( a ) ;
            tools.add( item ) ;
            m.add( item ) ;
        }
        m.add( new JCheckBoxMenuItem( valueAction ) ) ;
        m.addSeparator() ;
        m.add( zoomInAction ) ;
        m.add( zoomOutAction ) ;
        m.add( fitAction ) ;
        m.addSeparator() ;
        m.add( matchAction ) ;
        return m ;
    }

    // ---------------- Session view (zoom and position) ----------------

    /** {zoom (0 = fitting), centre x, centre y} with the centre as fractions of the image; null with no image. */
    public double[] captureView() {
        if( model.getImageDocument().isEmpty() ) return pendingView ;
        double[] c = canvas.viewCentre() ;
        return new double[]{ canvas.isFitting() ? 0 : canvas.getZoom(), c[0], c[1] } ;
    }

    /** Shows the image at this zoom and centre, now or once it has loaded. */
    public void applyView( double zoomLevel, double cx, double cy ) {
        pendingView = new double[]{ zoomLevel, cx, cy } ;
        if( model.getImageDocument().isPresent() ) applyPendingView() ;
    }

    private void applyPendingView() {
        if( pendingView == null ) return ;
        double[] v = pendingView ;
        pendingView = null ;
        javax.swing.SwingUtilities.invokeLater( () -> canvas.showAt( v[0], v[1], v[2] ) ) ;
    }

    // ---------------- Model -> panel ----------------

    private void showState( ImageState state, ImageDocument doc ) {
        boolean has = state != null ;
        closeAction  .setEnabled( has ) ;
        valueAction  .setEnabled( has ) ;
        valueAction  .putValue( Action.SELECTED_KEY, has && state.valueView() ) ;
        zoomInAction .setEnabled( doc != null ) ;
        zoomOutAction.setEnabled( doc != null ) ;
        fitAction    .setEnabled( doc != null ) ;

        if( !has ) {
            cancelLoad() ;
            canvas.setDocument( null, null ) ;
            setSubtitle( "" ) ;
            zoomLabel.setText( "—" ) ;
            cards.show( body, CARD_EMPTY ) ;
            return ;
        }
        if( doc == null ) {
            setSubtitle( state.path().getName() ) ;
            load( state.path() ) ;
            return ;
        }
        setSubtitle( String.format( Locale.ROOT, "%s · %d × %d px", doc.source().getName(), doc.width(), doc.height() ) ) ;
        canvas.setDocument( doc, shownImage( state, doc ) ) ;
        canvas.setSample( model.getImageSample().orElse( null ) ) ;
        cards.show( body, CARD_IMAGE ) ;
        applyPendingView() ;
    }

    /** The original, or the value view (made in the background the first time). */
    private BufferedImage shownImage( ImageState state, ImageDocument doc ) {
        if( !state.valueView() ) return doc.original() ;
        BufferedImage v = doc.valueImageIfReady().orElse( null ) ;
        if( v != null ) return v ;
        if( valueWorker == null ) {
            valueWorker = new SwingWorker<>() {
                @Override
                protected BufferedImage doInBackground() {
                    return doc.valueImage( this::isCancelled ).orElse( null ) ;
                }

                @Override
                protected void done() {
                    valueWorker = null ;
                    ImageState now = model.getImageState().orElse( null ) ;
                    if( now != null && now.valueView() && model.getImageDocument().orElse( null ) == doc ) {
                        canvas.setShown( doc.valueImageIfReady().orElse( doc.original() ) ) ;
                    }
                }
            } ;
            valueWorker.execute() ;
        }
        return doc.original() ;   // until the value view is ready
    }

    // ---------------- Loading ----------------

    private void load( File file ) {
        if( loader != null && file.equals( loading ) ) return ;
        cancelLoad() ;
        if( !file.isFile() ) {
            relink( file ) ;
            return ;
        }
        loading = file ;
        loadingLabel.setText( "Loading " + file.getName() + "…" ) ;
        cards.show( body, CARD_LOADING ) ;
        loader = new SwingWorker<>() {
            @Override
            protected ImageDocument doInBackground() throws IOException {
                return ImageDocument.load( file ) ;
            }

            @Override
            protected void done() {
                if( loader != this ) return ;   // superseded
                loader  = null ;
                loading = null ;
                if( isCancelled() ) return ;
                try {
                    model.imageLoaded( get() ) ;
                }
                catch( Exception e ) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e ;
                    JOptionPane.showMessageDialog( ImagePanel.this, "Could not open the image:\n" + cause.getMessage(),
                                                   StudioFrame.APP_NAME, JOptionPane.ERROR_MESSAGE ) ;
                    model.clearImage() ;
                }
            }
        } ;
        loader.execute() ;
    }

    private void cancelLoad() {
        if( loader != null ) loader.cancel( true ) ;
        loader  = null ;
        loading = null ;
    }

    /** The image file is gone: offer to find it (keeping the sample and value view), or go on without it. */
    private void relink( File missing ) {
        cards.show( body, CARD_EMPTY ) ;
        Object[] options = { "Locate…", "Continue without it" } ;
        int answer = JOptionPane.showOptionDialog( this,
                "The image " + missing.getName() + " can't be found at\n" + missing.getParent()
                + "\nIt may have been moved or renamed.",
                "Image not found", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0] ) ;
        if( answer == 0 ) {
            JFileChooser chooser = chooser( "Locate " + missing.getName() ) ;
            if( chooser.showOpenDialog( this ) == JFileChooser.APPROVE_OPTION ) {
                File f = chooser.getSelectedFile() ;
                rememberDir( f ) ;
                ImageState s = model.getImageState().orElse( null ) ;
                model.restoreImage( s != null ? new ImageState( f, s.valueView(), s.sample() ) : new ImageState( f, false, null ) ) ;
                return ;
            }
        }
        model.clearImage() ;
    }

    private void chooseImage() {
        JFileChooser chooser = chooser( "Open image" ) ;
        if( chooser.showOpenDialog( this ) != JFileChooser.APPROVE_OPTION ) return ;
        File f = chooser.getSelectedFile() ;
        rememberDir( f ) ;
        model.openImage( f ) ;
    }

    private JFileChooser chooser( String title ) {
        JFileChooser chooser = new JFileChooser( lastDir() ) ;
        chooser.setDialogTitle( title ) ;
        chooser.setFileFilter( new FileNameExtensionFilter( "Images", ImageIO.getReaderFileSuffixes() ) ) ;
        return chooser ;
    }

    private File lastDir() {
        File dir = new File( prefs.get( PREF_LAST_DIR, System.getProperty( "user.home" ) ) ) ;
        return dir.isDirectory() ? dir : new File( System.getProperty( "user.home" ) ) ;
    }

    private void rememberDir( File f ) {
        File dir = f.getAbsoluteFile().getParentFile() ;
        if( dir != null ) prefs.put( PREF_LAST_DIR, dir.getPath() ) ;
    }

    // ---------------- Building ----------------

    private JComponent emptyCard() {
        JPanel p = new JPanel( new GridBagLayout() ) ;
        JPanel inner = new JPanel() ;
        inner.setOpaque( false ) ;
        inner.setLayout( new BoxLayout( inner, BoxLayout.Y_AXIS ) ) ;
        JLabel hint = new JLabel( "Drop a photo here, or open one" ) ;
        hint.setForeground( UIManager.getColor( "Label.disabledForeground" ) ) ;
        hint.setAlignmentX( Component.CENTER_ALIGNMENT ) ;
        JButton open = Icons.iconOnly( new JButton( openAction ), Glyph.OPEN_IMAGE ) ;
        open.setIcon( Icons.of( Glyph.OPEN_IMAGE, 28 ) ) ;
        open.setAlignmentX( Component.CENTER_ALIGNMENT ) ;
        inner.add( hint ) ;
        inner.add( Box.createVerticalStrut( 8 ) ) ;
        inner.add( open ) ;
        p.add( inner ) ;
        return p ;
    }

    private JComponent imageCard() {
        JPanel rail = new JPanel() ;
        rail.setLayout( new BoxLayout( rail, BoxLayout.Y_AXIS ) ) ;
        rail.setBorder( BorderFactory.createEmptyBorder( 6, 6, 6, 4 ) ) ;
        ButtonGroup group = new ButtonGroup() ;
        for( Action a : List.of( pickAction, panAction, zoomToolAction ) ) {
            JToggleButton b = railButton( a ) ;
            group.add( b ) ;
            rail.add( b ) ;
            rail.add( Box.createVerticalStrut( 4 ) ) ;
        }
        rail.add( Box.createVerticalStrut( 8 ) ) ;
        rail.add( railButton( valueAction ) ) ;
        rail.add( Box.createVerticalGlue() ) ;

        scroll.setBorder( BorderFactory.createEmptyBorder() ) ;
        scroll.getViewport().setScrollMode( javax.swing.JViewport.BLIT_SCROLL_MODE ) ;

        JPanel p = new JPanel( new BorderLayout() ) ;
        p.add( rail, BorderLayout.WEST ) ;
        p.add( scroll, BorderLayout.CENTER ) ;
        SampleReadout readout = new SampleReadout( model, matchAction ) ;
        readout.setBorder( BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder( 1, 0, 0, 0, UIManager.getColor( "Component.borderColor" ) ),
                readout.getBorder() ) ) ;
        p.add( readout, BorderLayout.SOUTH ) ;
        return p ;
    }

    private static JToggleButton railButton( Action a ) {
        JToggleButton b = Icons.iconOnly( new JToggleButton( a ), glyphOf( a ) ) ;
        b.setAlignmentX( Component.CENTER_ALIGNMENT ) ;
        Dimension d = new Dimension( 30, 30 ) ;
        b.setPreferredSize( d ) ;
        b.setMaximumSize( d ) ;
        return b ;
    }

    private static JButton small( Action a, Glyph g ) {
        return Icons.iconOnly( new JButton( a ), g ) ;
    }

    private static Glyph glyphOf( Action a ) {
        Object name = a.getValue( Action.NAME ) ;
        if( "Pan".equals( name ) )  return Glyph.PAN ;
        if( "Zoom".equals( name ) ) return Glyph.SEARCH ;
        if( "Pick".equals( name ) ) return Glyph.EYEDROPPER ;
        return Glyph.VALUE ;
    }

    private Action toolAction( CanvasTool tool ) {
        Action a = action( tool.name(), null, tool.tooltip(), () -> selectTool( tool ) ) ;
        a.putValue( Action.SELECTED_KEY, false ) ;
        return a ;
    }

    private void selectTool( CanvasTool tool ) {
        canvas.setTool( tool ) ;
        panAction     .putValue( Action.SELECTED_KEY, tool == pan ) ;
        zoomToolAction.putValue( Action.SELECTED_KEY, tool == zoom ) ;
        pickAction    .putValue( Action.SELECTED_KEY, tool == pick ) ;
    }

    private static Action action( String name, KeyStroke key, String tip, Runnable run ) {
        Action a = new AbstractAction( name ) {
            @Override
            public void actionPerformed( ActionEvent e ) {
                run.run() ;
            }
        } ;
        if( key != null ) a.putValue( Action.ACCELERATOR_KEY, key ) ;
        if( tip != null ) a.putValue( Action.SHORT_DESCRIPTION, tip ) ;
        return a ;
    }

    /** Accepts an image file dropped anywhere on the panel. */
    private class FileDrop extends TransferHandler {
        @Override
        public boolean canImport( TransferSupport s ) {
            return s.isDataFlavorSupported( DataFlavor.javaFileListFlavor ) ;
        }

        @Override
        public boolean importData( TransferSupport s ) {
            try {
                @SuppressWarnings( "unchecked" )
                List<File> files = (List<File>) s.getTransferable().getTransferData( DataFlavor.javaFileListFlavor ) ;
                if( files.isEmpty() ) return false ;
                File f = files.get( 0 ) ;
                rememberDir( f ) ;
                model.openImage( f ) ;
                return true ;
            }
            catch( Exception e ) {
                return false ;
            }
        }
    }
}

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
import com.sandy.scratchpad.colorstudio.ui.image.tools.CropTool ;
import com.sandy.scratchpad.colorstudio.ui.image.tools.EyedropperTool ;
import com.sandy.scratchpad.colorstudio.ui.image.tools.PanTool ;
import com.sandy.scratchpad.colorstudio.image.filter.ValueStudy ;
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
import java.util.ArrayList ;
import java.util.List ;
import java.util.Locale ;
import java.util.function.Consumer ;
import java.util.prefs.Preferences ;

/**
 * Column 2, top: the reference image. A tool rail (Pick, Pan, Zoom, Crop, then
 * the Value study, Value view and Grid toggles), secondary toolbars as narrow
 * columns to its right (the active tool's own, if it has one, and the value
 * study's while it is on), a strip above the image for a tool that has one
 * (the crop tool), the image in a scroll pane, and the sample readout.
 * The grid's columns, rows and colour are app preferences, set with Grid options…;
 * so are the crop tool's preset aspect ratios, set with Crop options….
 * While the crop tool is active the canvas shows the whole file, with the
 * crop rectangle over it; otherwise it shows the (logically) cropped image.
 * Loads images in the background, from Open image…, a dropped file or a
 * session. Save image, Save image as… and Export image… write the raster
 * being shown (the image, its value view or a value study).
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

    private final CanvasTool     pan, zoom, pick ;
    private final CropTool       crop ;
    private       List<CropRatios.Ratio> cropRatios ;   // app preferences
    private       CanvasTool     activeTool ;
    private final ValueStudyBar  study ;     // on/off and the number of values are in the model's ImageState
    private final LineSketchBar  sketchBar ; // on/off and the detail are in the model's ImageState
    private       GridOptions    gridOptions ;   // app preferences; whether the grid shows is in the model's ImageState

    /** Secondary toolbars: narrow columns to the right of the tool rail (vertical space is scarce); hidden when there are none. */
    private final JPanel optionsHolder = new JPanel() ;
    /** The active tool's own strip above the image (e.g. the crop tool's, while cropping); hidden when there is none. */
    private final JPanel topHolder = new JPanel() ;

    private final Action openAction, closeAction, valueAction ;
    private final Action saveAction, saveAsAction, exportAction, extractAction ;
    private final Action zoomInAction, zoomOutAction, fitAction ;
    private final Action panAction, zoomToolAction, pickAction, studyAction, gridAction, gridOptionsAction ;
    private final Action cropAction, cropOptionsAction, sketchAction ;

    private final List<Consumer<String>> statusListeners = new ArrayList<>() ;

    private SwingWorker<ImageDocument, Void>  loader ;
    private File                              loading ;
    private SwingWorker<BufferedImage, Void>  valueWorker ;
    private SwingWorker<ValueStudy, Void>     studyWorker ;
    private SwingWorker<BufferedImage, Void>  sketchWorker ;
    private String                            sketchWorkerKey ;   // what sketchWorker is making
    private BufferedImage                     sketchComposite ;   // the last sketch drawn over a background, and from what
    private String                            sketchCompositeKey ;
    private String                            studyWorkerKey ;   // what studyWorker is making
    private SwingWorker<Void, Void>           saver ;

    /** Zoom and centre to show once the image has loaded (from a session); zoom 0 = fit. */
    private double[] pendingView ;

    public ImagePanel( StudioModel model ) {
        super( "Image" ) ;
        this.model = model ;

        pan  = new PanTool() ;
        zoom = new ZoomTool() ;
        pick = new EyedropperTool( model ) ;
        study = new ValueStudyBar( prefs, this::studyLevelsChosen ) ;
        gridOptions = GridOptions.load( prefs ) ;
        sketchBar   = new LineSketchBar( prefs, this::sketchDetailChosen, this::refreshShown ) ;
        cropRatios  = CropRatios.load( prefs ) ;
        crop = new CropTool( new CropTool.Host() {
            @Override public void applyCrop( java.awt.Rectangle r, boolean toFile ) { ImagePanel.this.applyCrop( r, toFile ) ; }
            @Override public void editCropRatios()                                  { ImagePanel.this.editCropRatios() ; }
            @Override public void cancelCrop()                                      { selectTool( pick ) ; }
        }, cropRatios ) ;
        crop.setGrid( gridOptions ) ;

        int menu = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() ;
        openAction    = action( "Open image…",  KeyStroke.getKeyStroke( KeyEvent.VK_I, menu | InputEvent.SHIFT_DOWN_MASK ),
                                "Open a reference photo (or drop an image file on this panel)", this::chooseImage ) ;
        closeAction   = action( "Close image",  null, "Take the image out of the session", model::clearImage ) ;
        saveAction    = action( "Save image",   null, "Write the image as shown (e.g. the value study) over its file", this::saveImage ) ;
        saveAsAction  = action( "Save image as…", null, "Write the image as shown to a new file and use that file from now on", this::saveImageAs ) ;
        exportAction  = action( "Export image…", null, "Write a copy of the image as shown; the image in use doesn't change", this::exportImage ) ;
        extractAction = action( "Extract palette…", null,
                                "Find the supply paints that best mix the image's main colours, then add them to "
                                + "the active palette or another open one, or open a new palette with them", this::extractPalette ) ;
        valueAction   = action( "Value view",   null, "Show the image in greys of the same lightness; samples keep their colour",
                                () -> model.setValueView( !model.getImageState().map( ImageState::valueView ).orElse( false ) ) ) ;
        zoomInAction  = action( "Zoom in",      KeyStroke.getKeyStroke( KeyEvent.VK_EQUALS, menu ), null, () -> canvas.zoomStep( +1 ) ) ;
        zoomOutAction = action( "Zoom out",     KeyStroke.getKeyStroke( KeyEvent.VK_MINUS, menu ),  null, () -> canvas.zoomStep( -1 ) ) ;
        fitAction     = action( "Fit",          KeyStroke.getKeyStroke( KeyEvent.VK_0, menu ),      "Fit the whole image in the view", canvas::fitToView ) ;
        panAction      = toolAction( pan ) ;
        zoomToolAction = toolAction( zoom ) ;
        pickAction     = toolAction( pick ) ;
        cropAction     = toolAction( crop ) ;
        cropOptionsAction = action( "Crop options…", null, "Add, remove or reorder the crop tool's preset aspect ratios",
                                    this::editCropRatios ) ;
        studyAction    = action( "Value study", null,
                                 "Show the image in a few values (dark, midtone, light…), each the median colour of its group; "
                                 + "works with any tool", () -> model.setValueStudy( studyOn() ? 0 : study.levels() ) ) ;
        gridAction     = action( "Grid", KeyStroke.getKeyStroke( KeyEvent.VK_G, menu | InputEvent.SHIFT_DOWN_MASK ),
                                 "Draw evenly spaced lines over the image, for transferring a drawing; "
                                 + "set its columns, rows and colour in Grid options…. Not saved into the image", this::toggleGrid ) ;
        gridOptionsAction = action( "Grid options…", null, "Choose how many columns and rows the grid has, and its colour", this::editGridOptions ) ;
        studyAction.putValue( Action.SELECTED_KEY, false ) ;
        gridAction .putValue( Action.SELECTED_KEY, false ) ;
        valueAction.putValue( Action.SELECTED_KEY, false ) ;
        sketchAction = action( "Line sketch", null,
                               "Show the image as line art; set how much detail above the image (low: only the big shapes). "
                               + "Works with any tool; Save and Export write it",
                               () -> model.setLineSketch( sketchOn() ? 0 : sketchBar.detail() ) ) ;
        sketchAction.putValue( Action.SELECTED_KEY, false ) ;
        Icons.withIcon( sketchAction, Glyph.SKETCH ) ;

        // Header: zoom controls, then open / close
        zoomLabel.putClientProperty( FlatClientProperties.STYLE_CLASS, "small" ) ;
        zoomLabel.setPreferredSize( new Dimension( 44, zoomLabel.getPreferredSize().height ) ) ;
        zoomLabel.setHorizontalAlignment( SwingConstants.CENTER ) ;
        Icons.withIcon( openAction,     Glyph.OPEN_IMAGE ) ;
        Icons.withIcon( closeAction,    Glyph.CLOSE ) ;
        Icons.withIcon( valueAction,    Glyph.VALUE ) ;
        Icons.withIcon( zoomInAction,   Glyph.ZOOM_IN ) ;
        Icons.withIcon( zoomOutAction,  Glyph.ZOOM_OUT ) ;
        Icons.withIcon( fitAction,      Glyph.FIT ) ;
        Icons.withIcon( panAction,      Glyph.PAN ) ;
        Icons.withIcon( zoomToolAction, Glyph.SEARCH ) ;
        Icons.withIcon( pickAction,     Glyph.EYEDROPPER ) ;
        Icons.withIcon( cropAction,     Glyph.CROP ) ;
        Icons.withIcon( studyAction,    Glyph.VALUE_STUDY ) ;
        Icons.withIcon( gridAction,     Glyph.GRID ) ;
        Icons.withIcon( saveAction,     Glyph.SAVE ) ;
        Icons.withIcon( saveAsAction,   Glyph.SAVE_AS ) ;
        Icons.withIcon( exportAction,   Glyph.EXPORT ) ;
        Icons.withIcon( extractAction,  Glyph.EXTRACT_PALETTE ) ;

        addHeaderControl( small( zoomOutAction, Glyph.ZOOM_OUT ) ) ;
        addHeaderControl( zoomLabel ) ;
        addHeaderControl( small( zoomInAction, Glyph.ZOOM_IN ) ) ;
        addHeaderControl( small( fitAction, Glyph.FIT ) ) ;
        addHeaderControl( new JLabel( " " ) ) ;
        addHeaderControl( small( openAction, Glyph.OPEN_IMAGE ) ) ;
        addHeaderControl( small( saveAction, Glyph.SAVE ) ) ;
        addHeaderControl( small( saveAsAction, Glyph.SAVE_AS ) ) ;
        addHeaderControl( small( exportAction, Glyph.EXPORT ) ) ;
        addHeaderControl( small( extractAction, Glyph.EXTRACT_PALETTE ) ) ;
        addHeaderControl( small( closeAction, Glyph.CLOSE ) ) ;

        body.add( emptyCard(), CARD_EMPTY ) ;
        loadingLabel.setForeground( UIManager.getColor( "Label.disabledForeground" ) ) ;
        body.add( loadingLabel, CARD_LOADING ) ;
        body.add( imageCard(), CARD_IMAGE ) ;
        setBody( body ) ;

        setTransferHandler( new FileDrop() ) ;
        canvas.setTransferHandler( getTransferHandler() ) ;
        canvas.addZoomListener( z -> zoomLabel.setText( Math.round( z * 100 ) + "%" ) ) ;
        study.setSelectionListener( this::refreshOutline ) ;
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
            else if( e instanceof ModelEvent.ImageSampleChanged s && !cropping() ) canvas.setSample( s.sample() ) ;
        } ) ;
    }

    /**
     * Puts the window's Maximize / Restore button at the end of the header.
     * Its icon and tooltip follow the action, which the window keeps up to date.
     */
    public void addMaximizeButton( Action maximize ) {
        JButton b = Icons.iconOnly( new JButton( maximize ), Glyph.MAXIMIZE ) ;
        b.setIcon( (javax.swing.Icon) maximize.getValue( Action.SMALL_ICON ) ) ;
        addHeaderControl( b ) ;
    }

    /** The Image menu: the same commands as the panel. */
    public JMenu buildMenu() {
        JMenu m = new JMenu( "Image" ) ;
        m.add( openAction ) ;
        m.add( saveAction ) ;
        m.add( saveAsAction ) ;
        m.add( exportAction ) ;
        m.add( closeAction ) ;
        m.addSeparator() ;
        m.add( extractAction ) ;
        m.addSeparator() ;
        ButtonGroup tools = new ButtonGroup() ;
        for( Action a : List.of( pickAction, panAction, zoomToolAction, cropAction ) ) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem( a ) ;
            tools.add( item ) ;
            m.add( item ) ;
        }
        m.add( new JCheckBoxMenuItem( studyAction ) ) ;
        m.add( new JCheckBoxMenuItem( valueAction ) ) ;
        m.add( new JCheckBoxMenuItem( sketchAction ) ) ;
        m.add( new JCheckBoxMenuItem( gridAction ) ) ;
        m.add( gridOptionsAction ) ;
        m.add( cropOptionsAction ) ;
        m.addSeparator() ;
        m.add( zoomInAction ) ;
        m.add( zoomOutAction ) ;
        m.add( fitAction ) ;
        return m ;
    }

    /** Called with a short message for the status bar (e.g. after an export). */
    public void addStatusListener( Consumer<String> l ) {
        statusListeners.add( l ) ;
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
        studyAction  .setEnabled( has ) ;
        studyAction  .putValue( Action.SELECTED_KEY, has && state.studyOn() ) ;
        if( has && state.studyOn() ) study.setLevels( state.valueStudy() ) ;
        if( ( !has || !state.studyOn() ) && studyWorker != null ) {
            studyWorker.cancel( false ) ;
            studyWorker    = null ;
            studyWorkerKey = null ;
        }
        sketchAction .setEnabled( has ) ;
        sketchAction .putValue( Action.SELECTED_KEY, has && state.sketchOn() ) ;
        if( has && state.sketchOn() ) sketchBar.setDetail( state.lineSketch() ) ;
        if( ( !has || !state.sketchOn() ) && sketchWorker != null ) {
            sketchWorker.cancel( false ) ;
            sketchWorker    = null ;
            sketchWorkerKey = null ;
            sketchBar.setWorking( false ) ;
        }
        gridAction   .setEnabled( has ) ;
        gridAction   .putValue( Action.SELECTED_KEY, has && state.grid() ) ;
        canvas.setGrid( has && state.grid() ? gridOptions : null ) ;
        updateOptionsBars() ;
        updateSaveActions() ;
        valueAction  .setEnabled( has ) ;
        valueAction  .putValue( Action.SELECTED_KEY, has && state.valueView() ) ;
        cropAction   .setEnabled( doc != null ) ;
        if( doc == null && cropping() ) selectTool( pick ) ;   // nothing to crop now
        zoomInAction .setEnabled( doc != null ) ;
        zoomOutAction.setEnabled( doc != null ) ;
        fitAction    .setEnabled( doc != null ) ;

        if( !has ) {
            cancelLoad() ;
            canvas.setDocument( null, null ) ;
            refreshOutline() ;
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
        if( cropping() ) {   // the whole file, with the crop rectangle over it
            ImageDocument full = model.getFullImageDocument().orElse( doc ) ;
            setSubtitle( String.format( Locale.ROOT, "%s · %d × %d px · cropping", full.source().getName(), full.width(), full.height() ) ) ;
            canvas.setGrid( null ) ;
            canvas.setDocument( full, full.original() ) ;
            canvas.setSample( null ) ;
            updateSaveActions() ;
            cards.show( body, CARD_IMAGE ) ;
            refreshOutline() ;
            return ;
        }
        setSubtitle( String.format( Locale.ROOT, "%s · %d × %d px%s", doc.source().getName(), doc.width(), doc.height(),
                                    state.crop() != null ? " (cropped)" : "" ) ) ;
        canvas.setDocument( doc, shownImage( state, doc ) ) ;
        canvas.setSample( model.getImageSample().orElse( null ) ) ;
        updateSaveActions() ;
        cards.show( body, CARD_IMAGE ) ;
        applyPendingView() ;
        refreshOutline() ;
    }

    /** Shows what the image should look like now (after a tool, a setting or a background render changed it). */
    private void refreshShown() {
        ImageState    state = model.getImageState().orElse( null ) ;
        ImageDocument doc   = model.getImageDocument().orElse( null ) ;
        if( state == null || doc == null || canvas.getDocument() != doc ) return ;
        canvas.setShown( shownImage( state, doc ) ) ;
        updateSaveActions() ;
        refreshOutline() ;
    }

    // ---------------- Value study outlines ----------------

    private SwingWorker<byte[], Void> outliner ;
    private String                       outlineKey ;   // what the overlay shows, or is being made for

    /**
     * Marks, over the image, where the chosen value-study swatches are: a
     * thin line round each area and sparse dots inside. The mask is made in
     * the background; the canvas draws it at screen resolution. Not part of
     * the image: Save and Export leave it out.
     */
    private void refreshOutline() {
        ImageState    state = model.getImageState().orElse( null ) ;
        ImageDocument doc   = model.getImageDocument().orElse( null ) ;
        java.util.Set<Integer> chosen = study.selectedGroups() ;
        if( state == null || doc == null || !state.studyOn() || chosen.isEmpty() || canvas.getDocument() != doc ) {
            if( outliner != null ) outliner.cancel( true ) ;
            outliner   = null ;
            outlineKey = null ;
            canvas.setOverlayMask( null ) ;
            return ;
        }
        ValueStudy vs = doc.valueStudyIfReady( state.valueStudy(), state.valueView() ).orElse( null ) ;
        if( vs == null ) return ;   // being made; this runs again when it is ready

        String key = System.identityHashCode( vs ) + "/" + chosen ;
        if( key.equals( outlineKey ) ) return ;
        if( outliner != null ) outliner.cancel( true ) ;
        outlineKey = key ;
        SwingWorker<byte[], Void> w = new SwingWorker<>() {
            @Override
            protected byte[] doInBackground() {
                return vs.mask( chosen, this::isCancelled ) ;
            }

            @Override
            protected void done() {
                if( outliner != this ) return ;
                outliner = null ;
                if( isCancelled() || !key.equals( outlineKey ) ) return ;
                try {
                    byte[] m = get() ;
                    if( m != null ) canvas.setOverlayMask( m ) ;
                }
                catch( Exception ignored ) {
                    // keep what is shown
                }
            }
        } ;
        outliner = w ;
        w.execute() ;
    }

    /**
     * What to draw: the value study while it is on, else the original
     * or the value view. Renders are made in the background the first time;
     * meanwhile what is on screen stays (or, for a new image, the original).
     */
    private BufferedImage shownImage( ImageState state, ImageDocument doc ) {
        if( state.sketchOn() ) return sketchImage( state, doc ) ;
        if( state.studyOn() ) return studyImage( state, doc ) ;
        return baseImage( state, doc ) ;
    }

    private BufferedImage studyImage( ImageState state, ImageDocument doc ) {
        int     levels = state.valueStudy() ;
        boolean grey   = state.valueView() ;
        ValueStudy ready = doc.valueStudyIfReady( levels, grey ).orElse( null ) ;
        if( ready != null ) {
            study.showGroups( ready.groups() ) ;
            return ready.image() ;
        }
        String key = System.identityHashCode( doc ) + "/" + levels + "/" + grey ;
        if( studyWorker == null || !key.equals( studyWorkerKey ) ) {
            if( studyWorker != null ) studyWorker.cancel( false ) ;
            study.showGroups( null ) ;
            studyWorkerKey = key ;
            studyWorker = new SwingWorker<>() {
                @Override
                protected ValueStudy doInBackground() {
                    return doc.valueStudy( levels, grey, this::isCancelled ).orElse( null ) ;
                }

                @Override
                protected void done() {
                    if( studyWorker == this ) {
                        studyWorker    = null ;
                        studyWorkerKey = null ;
                    }
                    if( !isCancelled() ) refreshShown() ;
                }
            } ;
            studyWorker.execute() ;
        }
        BufferedImage now = canvas.getDocument() == doc ? canvas.getShown() : null ;
        return now != null ? now : baseImage( state, doc ) ;
    }

    /**
     * The line sketch (made in the background the first time at each
     * detail), over the faded image if the strip asks for it; meanwhile what
     * is on screen stays, with "Drawing…" showing.
     */
    private BufferedImage sketchImage( ImageState state, ImageDocument doc ) {
        int detail = state.lineSketch() ;
        BufferedImage ready = doc.lineSketchIfReady( detail ).orElse( null ) ;
        if( ready != null ) {
            sketchBar.setWorking( false ) ;
            if( !sketchBar.background() ) return ready ;
            BufferedImage back = underSketch( state, doc ) ;
            String key = System.identityHashCode( ready ) + "/" + System.identityHashCode( back ) + "/" + sketchBar.fade() ;
            if( !key.equals( sketchCompositeKey ) ) {
                sketchComposite    = com.sandy.scratchpad.colorstudio.image.filter.LineSketch.overBackground( ready, back, sketchBar.fade() ) ;
                sketchCompositeKey = key ;
            }
            return sketchComposite ;
        }
        String key = System.identityHashCode( doc ) + "/" + detail ;
        if( sketchWorker == null || !key.equals( sketchWorkerKey ) ) {
            if( sketchWorker != null ) sketchWorker.cancel( false ) ;
            sketchWorkerKey = key ;
            sketchBar.setWorking( true ) ;
            sketchWorker = new SwingWorker<>() {
                @Override
                protected BufferedImage doInBackground() {
                    return doc.lineSketch( detail, this::isCancelled ).orElse( null ) ;
                }

                @Override
                protected void done() {
                    if( sketchWorker == this ) {
                        sketchWorker    = null ;
                        sketchWorkerKey = null ;
                        sketchBar.setWorking( false ) ;
                    }
                    if( !isCancelled() ) refreshShown() ;
                }
            } ;
            sketchWorker.execute() ;
        }
        BufferedImage now = canvas.getDocument() == doc ? canvas.getShown() : null ;
        return now != null ? now : doc.original() ;
    }

    /**
     * What the image would show without the sketch, to go behind it: the
     * value study while it is on, else the original or the value view. Any
     * of these still being made is started, and the original stands in
     * until it is ready (its worker redraws the image when done).
     */
    private BufferedImage underSketch( ImageState state, ImageDocument doc ) {
        if( state.studyOn() ) {
            boolean ready = doc.valueStudyIfReady( state.valueStudy(), state.valueView() ).isPresent() ;
            BufferedImage s = studyImage( state, doc ) ;   // shows its groups, or starts making it
            return ready ? s : baseImage( state, doc ) ;
        }
        return baseImage( state, doc ) ;
    }

    /** The original, or the value view (made in the background the first time). */
    private BufferedImage baseImage( ImageState state, ImageDocument doc ) {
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
                    refreshShown() ;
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
                model.restoreImage( s != null ? s.withPath( f ) : new ImageState( f, false, null ) ) ;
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
        for( Action a : List.of( pickAction, panAction, zoomToolAction, cropAction ) ) {
            JToggleButton b = railButton( a ) ;
            group.add( b ) ;
            rail.add( b ) ;
            rail.add( Box.createVerticalStrut( 4 ) ) ;
        }
        rail.add( Box.createVerticalStrut( 8 ) ) ;
        rail.add( railButton( studyAction ) ) ;
        rail.add( Box.createVerticalStrut( 4 ) ) ;
        rail.add( railButton( valueAction ) ) ;
        rail.add( Box.createVerticalStrut( 4 ) ) ;
        rail.add( railButton( sketchAction ) ) ;
        rail.add( Box.createVerticalStrut( 4 ) ) ;
        rail.add( railButton( gridAction ) ) ;
        rail.add( Box.createVerticalGlue() ) ;

        scroll.setBorder( BorderFactory.createEmptyBorder() ) ;
        scroll.getViewport().setScrollMode( javax.swing.JViewport.BLIT_SCROLL_MODE ) ;

        optionsHolder.setLayout( new BoxLayout( optionsHolder, BoxLayout.X_AXIS ) ) ;
        optionsHolder.setVisible( false ) ;
        JPanel west = new JPanel() ;
        west.setLayout( new BoxLayout( west, BoxLayout.X_AXIS ) ) ;
        rail.setAlignmentY( Component.TOP_ALIGNMENT ) ;
        optionsHolder.setAlignmentY( Component.TOP_ALIGNMENT ) ;
        west.add( rail ) ;
        west.add( optionsHolder ) ;

        topHolder.setLayout( new BoxLayout( topHolder, BoxLayout.Y_AXIS ) ) ;
        topHolder.setVisible( false ) ;
        topHolder.setBorder( BorderFactory.createMatteBorder( 0, 0, 1, 0, UIManager.getColor( "Component.borderColor" ) ) ) ;
        JPanel centre = new JPanel( new BorderLayout() ) ;
        centre.add( topHolder, BorderLayout.NORTH ) ;
        centre.add( scroll, BorderLayout.CENTER ) ;

        JPanel p = new JPanel( new BorderLayout() ) ;
        p.add( west, BorderLayout.WEST ) ;
        p.add( centre, BorderLayout.CENTER ) ;
        SampleReadout readout = new SampleReadout( model ) ;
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
        if( "Value study".equals( name ) ) return Glyph.VALUE_STUDY ;
        if( "Grid".equals( name ) ) return Glyph.GRID ;
        if( "Crop".equals( name ) ) return Glyph.CROP ;
        if( "Line sketch".equals( name ) ) return Glyph.SKETCH ;
        return Glyph.VALUE ;
    }

    private Action toolAction( CanvasTool tool ) {
        Action a = action( tool.name(), null, tool.tooltip(), () -> selectTool( tool ) ) ;
        a.putValue( Action.SELECTED_KEY, false ) ;
        return a ;
    }

    private void selectTool( CanvasTool tool ) {
        boolean wasCropping = cropping() ;
        activeTool = tool ;
        canvas.setTool( tool ) ;
        panAction     .putValue( Action.SELECTED_KEY, tool == pan ) ;
        zoomToolAction.putValue( Action.SELECTED_KEY, tool == zoom ) ;
        pickAction    .putValue( Action.SELECTED_KEY, tool == pick ) ;
        cropAction    .putValue( Action.SELECTED_KEY, tool == crop ) ;
        if( tool == crop ) beginCrop() ;
        if( wasCropping != cropping() ) {   // the canvas changes between the whole file and the cropped image
            showState( model.getImageState().orElse( null ), model.getImageDocument().orElse( null ) ) ;
        }
        updateOptionsBars() ;
    }

    /** A number of values was picked on the study's toolbar. */
    private void studyLevelsChosen() {
        if( studyOn() ) model.setValueStudy( study.levels() ) ;
    }

    private void toggleGrid() {
        model.getImageState().ifPresent( s -> model.setImageGrid( !s.grid() ) ) ;
    }

    // ---------------- Crop ----------------

    /** True while the crop tool is active: the canvas shows the whole file. */
    private boolean cropping() {
        return crop != null && activeTool == crop ;
    }

    /** Starts the crop tool from the current crop (or the whole image), over the whole file. */
    private void beginCrop() {
        ImageDocument full = model.getFullImageDocument().orElse( null ) ;
        ImageState    s    = model.getImageState().orElse( null ) ;
        if( full == null || s == null ) return ;
        ImageState.Crop c = s.crop() ;
        crop.begin( full.width(), full.height(),
                    c == null ? null : new java.awt.Rectangle( c.x(), c.y(), c.width(), c.height() ) ) ;
        canvas.repaint() ;
    }

    /**
     * The crop tool's Crop: crops the image logically (the session keeps the
     * rectangle; the file is unchanged) or, with Apply to file, writes the
     * cropped pixels over the file (after asking), which then becomes the
     * image, uncropped. Either way, back to Pick.
     */
    private void applyCrop( java.awt.Rectangle r, boolean toFile ) {
        ImageDocument full = model.getFullImageDocument().orElse( null ) ;
        if( full == null || model.getImageState().isEmpty() ) return ;
        ImageState.Crop c = new ImageState.Crop( r.x, r.y, r.width, r.height ) ;
        boolean whole = c.isWhole( full.width(), full.height() ) ;
        if( !toFile || whole ) {
            model.setImageCrop( whole ? null : c ) ;
            selectTool( pick ) ;
            String msg = whole ? "Showing the whole image" : "Cropped to " + r.width + " × " + r.height + " px (the file is unchanged)" ;
            statusListeners.forEach( l -> l.accept( msg ) ) ;
            return ;
        }
        File file = full.source() ;
        if( ImageDocument.formatFor( file ) != null ) {
            Object[] options = { "Crop file", "Cancel" } ;
            int answer = JOptionPane.showOptionDialog( this,
                    "Crop " + file.getName() + " to " + r.width + " × " + r.height + " px?\n"
                    + "The file is overwritten with the cropped original; this can't be undone.\n"
                    + "(Untick Apply to file to crop only in this session.)",
                    "Crop image file", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1] ) ;
            if( answer != 0 ) return ;
        }
        else {   // e.g. a .tif: can be read but not written
            file = chooseTarget( "Save cropped image as", full ) ;
            if( file == null ) return ;
        }
        BufferedImage raster = full.cropped( r.x, r.y, r.width, r.height ).original() ;
        selectTool( pick ) ;
        write( raster, file, true ) ;
    }

    /** Crop options…: OK keeps the ratios as app preferences and shows them in the crop tool. */
    private void editCropRatios() {
        List<CropRatios.Ratio> chosen = CropOptionsDialog.show( this, cropRatios ) ;
        if( chosen == null ) return ;
        cropRatios = chosen ;
        CropRatios.save( prefs, chosen ) ;
        crop.setRatios( chosen ) ;
    }

    /** Grid options…: changes show on the image as they are made; OK keeps them as app preferences. */
    private void editGridOptions() {
        GridOptions chosen = GridOptionsDialog.show( this, gridOptions, o -> {
            if( cropping() ) crop.setGrid( o ) ;   // the crop rectangle's grid follows as well
            else if( model.getImageState().map( ImageState::grid ).orElse( false ) ) canvas.setGrid( o ) ;
        } ) ;
        if( chosen == null ) return ;
        gridOptions = chosen ;
        gridOptions.save( prefs ) ;
        crop.setGrid( chosen ) ;
    }

    /** A detail was chosen on the line sketch's strip. */
    private void sketchDetailChosen() {
        if( sketchOn() ) model.setLineSketch( sketchBar.detail() ) ;
    }

    /** True if the line sketch is on (a view, like the value study: it works with any tool). */
    private boolean sketchOn() {
        return model.getImageState().map( ImageState::sketchOn ).orElse( false ) ;
    }

    /** True if the value study is on (it is a view, like the value view, so it works with any tool). */
    private boolean studyOn() {
        return model.getImageState().map( ImageState::studyOn ).orElse( false ) ;
    }

    /**
     * The secondary toolbars, each a narrow column to the right of the tool
     * rail, with a divider before each: the active tool's own (if any), then
     * the value study's while it is on.
     */
    private void updateOptionsBars() {
        // Strips above the image: the active tool's (e.g. crop), then the line sketch's while it is on
        List<JComponent> strips = new ArrayList<>() ;
        JComponent top = activeTool == null ? null : activeTool.topBar() ;
        if( top != null ) strips.add( top ) ;
        if( sketchOn() && !cropping() ) strips.add( sketchBar.component() ) ;
        if( !strips.equals( List.of( topHolder.getComponents() ) ) ) {
            topHolder.removeAll() ;
            for( JComponent s : strips ) {
                s.setAlignmentX( Component.LEFT_ALIGNMENT ) ;
                topHolder.add( s ) ;
            }
            topHolder.setVisible( !strips.isEmpty() ) ;
            topHolder.revalidate() ;
            topHolder.repaint() ;
        }

        List<JComponent> bars = new ArrayList<>() ;
        JComponent toolBar = activeTool == null ? null : activeTool.optionsBar() ;
        if( toolBar != null ) bars.add( toolBar ) ;
        if( studyOn() ) bars.add( study.component() ) ;
        if( bars.equals( List.of( optionsHolder.getComponents() ) ) ) return ;   // e.g. a spinner being clicked: leave it in place
        optionsHolder.removeAll() ;
        for( JComponent b : bars ) {
            b.setAlignmentY( Component.TOP_ALIGNMENT ) ;
            b.setBorder( BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder( 0, 1, 0, 0, UIManager.getColor( "Component.borderColor" ) ),
                    BorderFactory.createEmptyBorder( 6, 6, 6, 6 ) ) ) ;
            optionsHolder.add( b ) ;
        }
        optionsHolder.setVisible( !bars.isEmpty() ) ;
        optionsHolder.revalidate() ;
        optionsHolder.repaint() ;
    }

    // ---------------- Save, Save as, Export ----------------

    private void extractPalette() {
        ImageDocument doc = model.getImageDocument().orElse( null ) ;
        if( doc == null ) return ;
        ExtractPaletteDialog.show( this, model, doc, prefs, msg -> statusListeners.forEach( l -> l.accept( msg ) ) ) ;
    }

    private void updateSaveActions() {
        ImageDocument doc = model.getImageDocument().orElse( null ) ;
        extractAction.setEnabled( doc != null ) ;
        boolean ready = doc != null && canvas.getDocument() == doc && canvas.getShown() != null && saver == null ;
        // Save needs something to save: the file already holds the original pixels
        boolean cropped = model.getImageState().map( s -> s.crop() != null ).orElse( false ) ;
        saveAction  .setEnabled( ready && ( canvas.getShown() != doc.original() || cropped ) ) ;
        saveAsAction.setEnabled( ready ) ;
        exportAction.setEnabled( ready ) ;
    }

    /** What is being shown, in words, for dialogs and file names. */
    private String shownDescription( ImageDocument doc ) {
        BufferedImage shown = canvas.getShown() ;
        boolean cropped = model.getImageState().map( s -> s.crop() != null ).orElse( false ) ;
        if( shown == doc.original() ) return cropped ? "the cropped image" : "the image" ;
        if( sketchOn() ) return "the line sketch (detail " + sketchBar.detail() + ")"
                                + ( sketchBar.background() ? " over the faded image" : "" ) ;
        boolean grey = model.getImageState().map( ImageState::valueView ).orElse( false ) ;
        if( studyOn() ) return "the " + ( grey ? "grey " : "" ) + "value study (" + study.levels() + " values)" ;
        return "the value view" ;
    }

    /** A suffix for a new file's name that says what it holds, e.g. "-values3". */
    private String shownSuffix( ImageDocument doc ) {
        if( canvas.getShown() == doc.original() ) {
            return model.getImageState().map( s -> s.crop() != null ).orElse( false ) ? "-crop" : "-copy" ;
        }
        if( sketchOn() ) return "-sketch" + sketchBar.detail() ;
        if( studyOn() ) return "-values" + study.levels() ;
        return "-value" ;
    }

    /** Writes what is shown over the image's own file, which then holds those pixels. */
    private void saveImage() {
        ImageDocument doc = model.getImageDocument().orElse( null ) ;
        if( doc == null || canvas.getShown() == null ) return ;
        File file = doc.source() ;
        if( ImageDocument.formatFor( file ) == null ) {
            saveImageAs() ;   // e.g. a .tif: can be read but not written
            return ;
        }
        Object[] options = { "Save", "Cancel" } ;
        int answer = JOptionPane.showOptionDialog( this,
                "Replace the pixels of " + file.getName() + " with " + shownDescription( doc ) + "?\n"
                + "The file is overwritten; this can't be undone.\n"
                + "(Export image… writes a copy instead.)",
                "Save image", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1] ) ;
        if( answer != 0 ) return ;
        write( canvas.getShown(), file, true ) ;
    }

    /** Writes what is shown to a new file, which becomes the image in use. */
    private void saveImageAs() {
        ImageDocument doc = model.getImageDocument().orElse( null ) ;
        if( doc == null || canvas.getShown() == null ) return ;
        File f = chooseTarget( "Save image as", doc ) ;
        if( f != null ) write( canvas.getShown(), f, true ) ;
    }

    /** Writes a copy of what is shown; the image in use stays as it is. */
    private void exportImage() {
        ImageDocument doc = model.getImageDocument().orElse( null ) ;
        if( doc == null || canvas.getShown() == null ) return ;
        File f = chooseTarget( "Export image", doc ) ;
        if( f != null ) write( canvas.getShown(), f, false ) ;
    }

    /** Asks for a file to write to (adding .png if no image type is given); null if cancelled. */
    private File chooseTarget( String title, ImageDocument doc ) {
        File src = doc.source() ;
        String base = src.getName().replaceFirst( "\\.[^.]*$", "" ) ;
        JFileChooser chooser = new JFileChooser( lastDir() ) ;
        chooser.setDialogTitle( title ) ;
        chooser.setFileFilter( new FileNameExtensionFilter( "PNG, JPEG, BMP or GIF image", ImageDocument.WRITABLE.toArray( new String[0] ) ) ) ;
        chooser.setSelectedFile( new File( lastDir(), base + shownSuffix( doc ) + ".png" ) ) ;
        if( chooser.showSaveDialog( this ) != JFileChooser.APPROVE_OPTION ) return null ;
        File f = chooser.getSelectedFile() ;
        if( ImageDocument.formatFor( f ) == null ) f = new File( f.getPath() + ".png" ) ;
        if( f.exists() ) {
            int answer = JOptionPane.showConfirmDialog( this, f.getName() + " already exists. Replace it?",
                                                        title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE ) ;
            if( answer != JOptionPane.OK_OPTION ) return null ;
        }
        rememberDir( f ) ;
        return f ;
    }

    /**
     * Writes the raster in the background. With {@code adopt}, the file and
     * those pixels then become the image in use (keeping the zoom, position,
     * value view and sample position).
     */
    private void write( BufferedImage raster, File file, boolean adopt ) {
        if( saver != null ) return ;
        saver = new SwingWorker<>() {
            @Override
            protected Void doInBackground() throws IOException {
                ImageDocument.write( raster, file ) ;
                return null ;
            }

            @Override
            protected void done() {
                saver = null ;
                try {
                    get() ;
                }
                catch( Exception e ) {
                    updateSaveActions() ;
                    Throwable cause = e.getCause() != null ? e.getCause() : e ;
                    JOptionPane.showMessageDialog( ImagePanel.this, "Could not save the image:\n" + cause.getMessage(),
                                                   StudioFrame.APP_NAME, JOptionPane.ERROR_MESSAGE ) ;
                    return ;
                }
                if( adopt && model.getImageState().isPresent() ) {
                    double[] view = captureView() ;
                    if( view != null ) pendingView = view ;
                    model.replaceImage( ImageDocument.of( file, raster ) ) ;
                }
                updateSaveActions() ;
                String msg = ( adopt ? "Saved " : "Exported " ) + file.getName() ;
                statusListeners.forEach( l -> l.accept( msg ) ) ;
            }
        } ;
        updateSaveActions() ;
        saver.execute() ;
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

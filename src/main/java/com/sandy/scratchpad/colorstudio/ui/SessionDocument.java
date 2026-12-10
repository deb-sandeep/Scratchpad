package com.sandy.scratchpad.colorstudio.ui;

import com.sandy.scratchpad.colorstudio.colorwheel.HueFamily ;
import com.sandy.scratchpad.colorstudio.colorwheel.WheelMapper ;
import com.sandy.scratchpad.colorstudio.core.mixing.MixingModels ;
import com.sandy.scratchpad.colorstudio.core.mixing.OptimalMixSearch ;
import com.sandy.scratchpad.colorstudio.core.palette.ColorRef ;
import com.sandy.scratchpad.colorstudio.core.palette.CustomPalette ;
import com.sandy.scratchpad.colorstudio.core.palette.Ingredient ;
import com.sandy.scratchpad.colorstudio.io.PaletteFile ;
import com.sandy.scratchpad.colorstudio.io.SessionFile ;
import com.sandy.scratchpad.colorstudio.io.SessionFile.Session ;
import com.sandy.scratchpad.colorstudio.model.ImageState ;
import com.sandy.scratchpad.colorstudio.model.MixingState ;
import com.sandy.scratchpad.colorstudio.model.SearchSettings ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.model.Target ;
import com.sandy.scratchpad.colorstudio.model.ViewSettings ;
import com.sandy.scratchpad.colorstudio.model.ViewSettings.FillMode ;
import com.sandy.scratchpad.colorstudio.model.ViewSettings.PaletteSort ;
import com.sandy.scratchpad.colorstudio.model.WheelFilter ;

import javax.swing.JFileChooser ;
import javax.swing.JOptionPane ;
import javax.swing.filechooser.FileFilter ;
import java.awt.Component ;
import java.io.File ;
import java.io.IOException ;
import java.util.ArrayList ;
import java.util.EnumSet ;
import java.util.List ;
import java.util.Objects ;
import java.util.Set ;
import java.util.concurrent.CopyOnWriteArrayList ;
import java.util.prefs.Preferences ;

/**
 * Open and Save for sessions, and whether the session has unsaved changes.
 *
 * A session names its palette file; it never holds mixes. So saving a
 * session first makes sure the palette is saved, and opening one loads its
 * palette before putting back the rest. The selection is saved but doesn't by
 * itself make a session unsaved, since clicking around isn't a change of work.
 */
public class SessionDocument {

    public static final String UNTITLED = "untitled" ;

    private static final String PREF_LAST_DIR     = "sessionDir" ;
    private static final String PREF_LAST_SESSION = "lastSession" ;

    /** The window's side of a session: theme and panel sizes. */
    public interface Shell {
        SessionFile.Layout captureLayout() ;
        void applyLayout( SessionFile.Layout layout ) ;
    }

    private final StudioModel     model ;
    private final PaletteDocument paletteDoc ;
    private final Component       parent ;
    private final Preferences     prefs     = Preferences.userNodeForPackage( SessionDocument.class ) ;
    private final List<Runnable>  listeners = new CopyOnWriteArrayList<>() ;

    private File    file ;
    private Session saved ;
    private boolean dirty ;
    private Shell   shell ;

    public SessionDocument( StudioModel model, PaletteDocument paletteDoc, Component parent ) {
        this.model      = model ;
        this.paletteDoc = paletteDoc ;
        this.parent     = parent ;
        this.saved      = comparable( capture( model ) ) ;
        model.addListener( e -> refreshDirty() ) ;
    }

    public void setShell( Shell shell ) {
        this.shell = shell ;
    }

    /**
     * Opens the session that was open (or saved) last, if its file is still
     * there. Meant for launch: nothing is open yet, so nothing is asked.
     *
     * @return true if a session was opened
     */
    public boolean reopenLast() {
        String path = prefs.get( PREF_LAST_SESSION, null ) ;
        if( path == null ) return false ;
        File f = new File( path ) ;
        if( !f.isFile() ) {
            prefs.remove( PREF_LAST_SESSION ) ;
            return false ;
        }
        boolean ok = open( f ) ;
        if( !ok ) prefs.remove( PREF_LAST_SESSION ) ;   // don't fail the same way at every launch
        return ok ;
    }

    /** Called when the session's name or unsaved state changes. */
    public void addListener( Runnable l ) {
        listeners.add( l ) ;
    }

    public String getName() {
        return file == null ? UNTITLED : SessionFile.nameFromFile( file ) ;
    }

    public File getFile() {
        return file ;
    }

    public boolean isDirty() {
        return dirty ;
    }

    // ---------------- Commands ----------------

    public void open() {
        if( !confirmDiscard() ) return ;

        JFileChooser chooser = chooser( "Open session" ) ;
        if( chooser.showOpenDialog( parent ) != JFileChooser.APPROVE_OPTION ) return ;
        File f = chooser.getSelectedFile() ;
        rememberDir( f ) ;
        open( f ) ;
    }

    /** Opens this session file, asking first about unsaved palette changes. @return true if opened */
    public boolean open( File f ) {
        Session s ;
        try {
            s = SessionFile.read( f ) ;
        }
        catch( IOException e ) {
            error( "Could not open the session", e ) ;
            return false ;
        }

        List<String> problems = new ArrayList<>() ;
        if( !loadPalette( s.paletteFile(), problems ) ) return false ;

        restore( model, s ) ;
        if( shell != null && s.layout() != null ) shell.applyLayout( s.layout() ) ;
        int lost = s.mixing() == null ? 0 : s.mixing().ingredients().size() - model.getMixing().ingredients().size() ;
        if( lost > 0 ) problems.add( lost + " colour(s) in the mixing pane are no longer in the palette and were left out" ) ;

        file  = f ;
        saved = comparable( capture( model ) ) ;
        rememberLast( f ) ;
        refreshDirty() ;
        fireChanged() ;

        if( !problems.isEmpty() ) {
            JOptionPane.showMessageDialog( parent, String.join( "\n\n", problems ),
                                           "Open session", JOptionPane.WARNING_MESSAGE ) ;
        }
        return true ;
    }

    /** Saves to the current file, or asks for one. @return true if saved */
    public boolean save() {
        return file == null ? saveAs() : writeTo( file ) ;
    }

    /** @return true if saved */
    public boolean saveAs() {
        JFileChooser chooser = chooser( "Save session as" ) ;
        String base = file != null ? file.getName()
                    : ( model.getPaletteFile() != null ? PaletteFile.nameFromFile( model.getPaletteFile() ) : UNTITLED )
                      + SessionFile.EXTENSION ;
        chooser.setSelectedFile( new File( chooser.getCurrentDirectory(), base ) ) ;
        if( chooser.showSaveDialog( parent ) != JFileChooser.APPROVE_OPTION ) return false ;

        File f = SessionFile.withExtension( chooser.getSelectedFile() ) ;
        rememberDir( f ) ;
        if( f.exists() && !f.equals( file ) ) {
            int answer = JOptionPane.showConfirmDialog( parent,
                    f.getName() + " already exists. Replace it?", "Save session as",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE ) ;
            if( answer != JOptionPane.OK_OPTION ) return false ;
        }
        return writeTo( f ) ;
    }

    /**
     * If the session has unsaved changes, asks Save / Discard / Cancel.
     *
     * @return true if it is fine to go ahead and replace the session
     */
    public boolean confirmDiscard() {
        if( !dirty ) return true ;

        Object[] options = { "Save", "Discard", "Cancel" } ;
        int answer = JOptionPane.showOptionDialog( parent,
                "The session \"" + getName() + "\" has unsaved changes\n"
                + "(mixing pane, target, filters or view).",
                "Unsaved session", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE,
                null, options, options[0] ) ;
        if( answer == 0 ) return save() ;
        return answer == 1 ;
    }

    // ---------------- Model <-> session ----------------

    /** The model's working state as a session (palette path absolute, or null for an unsaved palette). */
    public static Session capture( StudioModel model ) {
        MixingState m = model.getMixing() ;

        Target t = model.getTarget().orElse( null ) ;
        SessionFile.TargetData target = t == null ? null
                : new SessionFile.TargetData( t.rgb().toHex(), t.placement().r(), t.placement().theta(),
                                              t.placement().lightness(), t.source().name(), t.label() ) ;

        SearchSettings ss = model.getSearchSettings() ;
        ViewSettings   v  = model.getView() ;
        WheelFilter    f  = model.getFilter() ;
        List<String> families = new ArrayList<>() ;
        for( HueFamily h : f.families() ) families.add( h.name() ) ;

        SessionFile.Results results = null ;
        if( !model.getSearchResults().isEmpty() || model.getMixBeforeSearch().isPresent() ) {
            List<SessionFile.Recipe> recipes = new ArrayList<>() ;
            for( OptimalMixSearch.Result r : model.getSearchResults() ) {
                recipes.add( new SessionFile.Recipe( parts( r.recipe() ), r.strength(), r.deltaE(), r.cost() ) ) ;
            }
            results = new SessionFile.Results( recipes,
                                               model.getMixBeforeSearch().map( SessionDocument::mixing ).orElse( null ),
                                               model.getLastSearchFill().map( SessionDocument::mixing ).orElse( null ) ) ;
        }

        File palette = model.getPaletteFile() ;
        return new Session( palette == null ? null : palette.getAbsolutePath(),
                            mixing( m ), target,
                            new SessionFile.Search( ss.maxColours(), ss.preferPalette(), ss.allowWater() ),
                            new SessionFile.View( v.fillMode().name(), v.fillStrength(), v.showLabels(), v.showGamut(),
                                                  v.paletteSort().name(), v.sliceLightness() ),
                            new SessionFile.Filter( f.name(), families, f.minR(), f.thetaFrom(), f.thetaTo() ),
                            model.getSelection(), results, null,
                            model.getImageState().map( SessionDocument::imageData ).orElse( null ) ) ;
    }

    private static SessionFile.ImageData imageData( ImageState s ) {
        return new SessionFile.ImageData( s.path().getAbsolutePath(), s.valueView(),
                                          s.sample() == null ? null : s.sample().x(),
                                          s.sample() == null ? null : s.sample().y() ) ;
    }

    private static List<SessionFile.Part> parts( List<Ingredient> recipe ) {
        List<SessionFile.Part> parts = new ArrayList<>() ;
        for( Ingredient i : recipe ) parts.add( new SessionFile.Part( i.ref().id(), i.parts() ) ) ;
        return parts ;
    }

    private static SessionFile.Mixing mixing( MixingState m ) {
        return new SessionFile.Mixing( parts( m.ingredients() ), m.name(), m.modelId(), m.strength(), m.editingMixId() ) ;
    }

    private static List<Ingredient> ingredients( List<SessionFile.Part> parts ) {
        List<Ingredient> out = new ArrayList<>() ;
        for( SessionFile.Part p : parts == null ? List.<SessionFile.Part>of() : parts ) {
            if( p != null && p.id() != null && p.parts() > 0 ) out.add( new Ingredient( ColorRef.of( p.id() ), p.parts() ) ) ;
        }
        if( out.size() > MixingState.MAX_INGREDIENTS ) out = out.subList( 0, MixingState.MAX_INGREDIENTS ) ;
        return List.copyOf( out ) ;
    }

    private static MixingState mixingState( SessionFile.Mixing m ) {
        if( m == null ) return null ;
        return new MixingState( ingredients( m.ingredients() ), m.name() == null ? "" : m.name(),
                                MixingModels.byId( m.model() ).id(),
                                m.strength() > 0 ? m.strength() : 1.0, m.editingMixId() ) ;
    }

    /**
     * Puts a session's working state into the model (its palette must already
     * be loaded). Missing parts fall back to the defaults, and names this
     * version doesn't know (a fill mode, a family) are skipped.
     */
    public static void restore( StudioModel model, Session s ) {
        MixingState mix = s.mixing() == null ? MixingState.EMPTY : mixingState( s.mixing() ) ;

        Target target = null ;
        if( s.target() != null ) {
            SessionFile.TargetData d = s.target() ;
            Target.Source source = parse( Target.Source.class, d.source(), Target.Source.WHEEL ) ;
            if( source == Target.Source.WHEEL || d.hex() == null ) {
                target = Target.atWheel( d.r(), d.theta(), d.lightness() ) ;
            }
            else {
                try {
                    target = new Target( WheelMapper.parseHex( d.hex() ),
                                         new WheelMapper.Placement( d.r(), d.theta(), d.lightness() ),
                                         source, d.label() ) ;
                }
                catch( IllegalArgumentException e ) {
                    target = Target.atWheel( d.r(), d.theta(), d.lightness() ) ;
                }
            }
        }

        SearchSettings search = SearchSettings.DEFAULT ;
        if( s.search() != null ) {
            search = new SearchSettings( Math.max( 1, Math.min( 3, s.search().maxColours() ) ),
                                         s.search().preferPalette(), s.search().allowWater() ) ;
        }

        ViewSettings view = ViewSettings.DEFAULT ;
        if( s.view() != null ) {
            SessionFile.View d = s.view() ;
            view = new ViewSettings( parse( FillMode.class, d.fillMode(), view.fillMode() ),
                                     d.fillStrength() > 0 ? d.fillStrength() : view.fillStrength(),
                                     d.labels(), d.gamut(),
                                     parse( PaletteSort.class, d.paletteSort(), view.paletteSort() ),
                                     d.sliceLightness() > 0 ? d.sliceLightness() : view.sliceLightness() ) ;
        }

        WheelFilter filter = WheelFilter.NONE ;
        if( s.filter() != null ) {
            SessionFile.Filter d = s.filter() ;
            Set<HueFamily> families = EnumSet.noneOf( HueFamily.class ) ;
            for( String n : d.families() == null ? List.<String>of() : d.families() ) {
                HueFamily h = parse( HueFamily.class, n, null ) ;
                if( h != null ) families.add( h ) ;
            }
            filter = new WheelFilter( d.name(), families, d.minR(), d.thetaFrom(), d.thetaTo() ) ;
        }

        List<StudioModel.SavedResult> results = new ArrayList<>() ;
        MixingState before = null, filled = null ;
        if( s.results() != null ) {
            for( SessionFile.Recipe r : s.results().recipes() == null ? List.<SessionFile.Recipe>of() : s.results().recipes() ) {
                List<Ingredient> recipe = ingredients( r.parts() ) ;
                if( !recipe.isEmpty() ) results.add( new StudioModel.SavedResult( recipe, r.strength() > 0 ? r.strength() : 1.0,
                                                                                  r.deltaE(), r.cost() ) ) ;
            }
            before = mixingState( s.results().beforeSearch() ) ;
            filled = mixingState( s.results().lastFilled() ) ;
        }

        model.restoreSession( mix, target, search, view, filter, s.selection(), results, before, filled ) ;

        // The image's pixels load afterwards (the image panel does it, and offers to relink a missing file)
        SessionFile.ImageData img = s.image() ;
        if( img == null ) model.clearImage() ;
        else {
            ImageState.Pixel sample = img.sampleX() != null && img.sampleY() != null
                                      ? new ImageState.Pixel( img.sampleX(), img.sampleY() ) : null ;
            model.restoreImage( new ImageState( new File( img.path() ), img.valueView(), sample ) ) ;
        }
    }

    // ---------------- Internals ----------------

    /**
     * Loads the session's palette, unless it is the palette already open and
     * saved. Asks about unsaved palette changes first.
     *
     * @return false if the user cancelled
     */
    private boolean loadPalette( String path, List<String> problems ) {
        File wanted  = path == null ? null : new File( path ) ;
        File current = model.getPaletteFile() ;
        if( wanted != null && current != null && wanted.getAbsoluteFile().equals( current.getAbsoluteFile() )
            && !model.isPaletteDirty() ) {
            return true ;
        }
        if( !paletteDoc.confirmDiscard() ) return false ;

        if( wanted == null ) {
            model.loadPalette( CustomPalette.EMPTY, StudioModel.UNTITLED, null ) ;
            return true ;
        }
        try {
            PaletteFile.Loaded loaded = PaletteFile.read( wanted, id -> model.findPaint( id ).isPresent() ) ;
            model.loadPalette( loaded.palette(), loaded.name(), wanted ) ;
            if( !loaded.unknownIds().isEmpty() ) {
                problems.add( "These colours in " + wanted.getName() + " could not be loaded and were left out:\n  "
                              + String.join( "\n  ", loaded.unknownIds() ) ) ;
            }
        }
        catch( IOException e ) {
            model.loadPalette( CustomPalette.EMPTY, StudioModel.UNTITLED, null ) ;
            problems.add( "The session's palette could not be opened, so it starts with an empty one:\n  "
                          + ( wanted.exists() ? e.getMessage() : wanted.getPath() + " (file not found)" ) ) ;
        }
        return true ;
    }

    private boolean writeTo( File f ) {
        if( !ensurePaletteSaved() ) return false ;
        try {
            Session s = capture( model ) ;
            if( shell != null ) s = s.withLayout( shell.captureLayout() ) ;
            SessionFile.write( f, s ) ;
            file  = f ;
            saved = comparable( s ) ;
            rememberLast( f ) ;
            refreshDirty() ;
            fireChanged() ;
            return true ;
        }
        catch( IOException e ) {
            error( "Could not save the session", e ) ;
            return false ;
        }
    }

    /**
     * The session only names the palette file, so unsaved palette changes
     * would be lost from it: save them first (an empty untitled palette is
     * fine as it is).
     */
    private boolean ensurePaletteSaved() {
        boolean untitled = model.getPaletteFile() == null ;
        boolean empty    = model.getPalette().members().isEmpty() ;
        if( !model.isPaletteDirty() && !( untitled && !empty ) ) return true ;
        if( untitled && empty ) return true ;

        Object[] options = { "Save palette", "Cancel" } ;
        int answer = JOptionPane.showOptionDialog( parent,
                "The session refers to the palette file, and the palette \"" + model.getPaletteName()
                + "\"\nhas unsaved changes. Save the palette first?",
                "Save session", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE,
                null, options, options[0] ) ;
        return answer == 0 && paletteDoc.save() ;
    }

    /** The parts that count for "unsaved": everything but the selection and the window layout. */
    private static Session comparable( Session s ) {
        return s.withoutPresentation() ;
    }

    private void rememberLast( File f ) {
        prefs.put( PREF_LAST_SESSION, f.getAbsolutePath() ) ;
    }

    private void refreshDirty() {
        if( model.isRestoring() ) return ;
        boolean d = !Objects.equals( comparable( capture( model ) ), saved ) ;
        if( d != dirty ) {
            dirty = d ;
            fireChanged() ;
        }
    }

    private void fireChanged() {
        listeners.forEach( Runnable::run ) ;
    }

    private static <E extends Enum<E>> E parse( Class<E> type, String name, E fallback ) {
        if( name == null ) return fallback ;
        try {
            return Enum.valueOf( type, name ) ;
        }
        catch( IllegalArgumentException e ) {
            return fallback ;
        }
    }

    private JFileChooser chooser( String title ) {
        JFileChooser chooser = new JFileChooser( lastDir() ) ;
        chooser.setDialogTitle( title ) ;
        chooser.setFileFilter( new FileFilter() {
            @Override
            public boolean accept( File f ) {
                return f.isDirectory() || f.getName().endsWith( SessionFile.EXTENSION ) ;
            }

            @Override
            public String getDescription() {
                return "Sessions (*" + SessionFile.EXTENSION + ")" ;
            }
        } ) ;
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

    private void error( String what, IOException e ) {
        JOptionPane.showMessageDialog( parent, what + ":\n" + e.getMessage(),
                                       StudioFrame.APP_NAME, JOptionPane.ERROR_MESSAGE ) ;
    }
}

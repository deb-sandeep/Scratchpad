package com.sandy.scratchpad.colorstudio.model;

import com.sandy.scratchpad.colorstudio.colorwheel.RgbColor ;
import com.sandy.scratchpad.colorstudio.image.ImageDocument ;
import com.sandy.scratchpad.colorstudio.image.filter.ValueStudy ;
import com.sandy.scratchpad.colorstudio.colorwheel.WheelPoint ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteManager ;
import com.sandy.scratchpad.colorstudio.core.gamut.Gamut ;
import com.sandy.scratchpad.colorstudio.core.mixing.ColorResolver ;
import com.sandy.scratchpad.colorstudio.core.mixing.Dilution ;
import com.sandy.scratchpad.colorstudio.core.mixing.MixExplainer ;
import com.sandy.scratchpad.colorstudio.core.mixing.MixingModel ;
import com.sandy.scratchpad.colorstudio.core.mixing.MixingModels ;
import com.sandy.scratchpad.colorstudio.core.mixing.OkLab ;
import com.sandy.scratchpad.colorstudio.core.mixing.OptimalMixSearch ;
import com.sandy.scratchpad.colorstudio.core.mixing.PaletteOptimiser ;
import com.sandy.scratchpad.colorstudio.core.mixing.ResolvedColor ;
import com.sandy.scratchpad.colorstudio.core.palette.ColorRef ;
import com.sandy.scratchpad.colorstudio.core.palette.CustomPalette ;
import com.sandy.scratchpad.colorstudio.core.palette.Ingredient ;
import com.sandy.scratchpad.colorstudio.core.palette.Mix ;
import com.sandy.scratchpad.colorstudio.model.command.CommandStack ;
import com.sandy.scratchpad.colorstudio.model.command.PaletteEditCommand ;
import com.sandy.scratchpad.colorstudio.model.event.ModelEvent ;
import com.sandy.scratchpad.colorstudio.model.event.ModelListener ;

import java.io.File ;
import java.util.ArrayList ;
import java.util.Collections ;
import java.util.List ;
import java.util.Objects ;
import java.util.Optional ;
import java.util.Set ;
import java.util.concurrent.CopyOnWriteArrayList ;
import java.util.function.UnaryOperator ;

/**
 * All application state, in one place. Panels read it and listen to it.
 *
 * Two kinds of state:
 * <ul>
 *   <li><b>Document state</b> (the custom palette and its mixes) changes
 *       only through commands on {@link #getCommands()}, so it can be undone.
 *       It is "dirty" while it differs from what was last opened or saved,
 *       so undoing back to the saved state clears the unsaved marker.</li>
 *   <li><b>View state</b> (selection, filter, view settings) and the
 *       mixing pane are set directly; they are not undoable.</li>
 * </ul>
 *
 * Colours are identified by id. A supply paint's id is its name; a mix's
 * is "mix:N". {@link #resolve} turns any of them into an actual colour.
 *
 * Grows milestone by milestone: target (M5), sessions (M6), image state (M7+).
 *
 * Not thread-safe: use it on the Swing event thread only.
 */
public class StudioModel {

    private final List<ModelListener> listeners = new CopyOnWriteArrayList<>() ;

    private PaletteManager supply   = new PaletteManager( List.of() ) ;
    private String         selected = null ;
    private WheelFilter    filter   = WheelFilter.NONE ;
    private Set<String>    matching = Set.of() ;
    private ViewSettings   view     = ViewSettings.DEFAULT ;

    /** The open palettes (tabs), in order; never empty. Each keeps its own undo history. */
    private final List<OpenPalette> open = new ArrayList<>( List.of( new OpenPalette() ) ) ;
    private int            active       = 0 ;
    private CustomPalette  palette      = CustomPalette.EMPTY ;   // the active palette's value
    private Gamut          gamut        = Gamut.EMPTY ;
    private ColorResolver  resolver     = newResolver( CustomPalette.EMPTY ) ;

    private MixingState    mixing       = MixingState.EMPTY ;
    private ResolvedColor  liveFull     = null ;   // straight from the tube
    private ResolvedColor  live         = null ;   // at the pane's strength

    private Target         target         = null ;
    private boolean        followingTarget = false ;
    private boolean        restoring       = false ;

    private ImageState     image          = null ;   // which image, value view, sample position
    private ImageDocument  imageDoc       = null ;   // its pixels in use (cropped, if there is a crop), once loaded
    private ImageDocument  imageFull      = null ;   // the file's pixels, uncropped
    private ImageSample    imageSample    = null ;
    private SearchSettings searchSettings = SearchSettings.DEFAULT ;
    private List<OptimalMixSearch.Result> searchResults = List.of() ;
    private MixingState    beforeSearch   = null ;   // the pane before a search result filled it
    private MixingState    lastFilled     = null ;   // what the last search result put in the pane

    public static final String UNTITLED = "Untitled" ;

    // ---------------- Listeners ----------------

    public void addListener( ModelListener l )    { listeners.add( l ) ;    }
    public void removeListener( ModelListener l ) { listeners.remove( l ) ; }

    /** Sends an event to every listener. Called by the model and by commands. */
    public void fire( ModelEvent event ) {
        for( ModelListener l : listeners ) {
            l.modelChanged( event ) ;
        }
    }

    // ---------------- Commands ----------------

    public CommandStack getCommands() {
        return commands() ;
    }

    // ---------------- Supply ----------------

    /** The user's paints, from palette.json. Read-only. */
    public PaletteManager getSupply() {
        return supply ;
    }

    public void setSupply( PaletteManager supply ) {
        this.supply = supply ;
        resolver    = newResolver( palette ) ;
        fire( new ModelEvent.SupplyLoaded( supply.getAll().size() ) ) ;
        if( selected != null && describe( selected ).isEmpty() ) setSelection( null ) ;
        refreshMatching() ;
        gamut = computeGamut( palette ) ;
        fire( new ModelEvent.PaletteChanged( palette ) ) ;
        refreshLiveMix() ;
    }

    /** The supply paint with this id (its name). */
    public Optional<PaletteColor> findPaint( String id ) {
        if( id == null ) return Optional.empty() ;
        for( PaletteColor c : supply.getAll() ) {
            if( c.getName().equals( id ) ) return Optional.of( c ) ;
        }
        return Optional.empty() ;
    }

    /** The actual colour of a paint or mix; empty if it can't be worked out. */
    public Optional<ResolvedColor> resolve( ColorRef ref ) {
        return ref == null ? Optional.empty() : resolver.resolve( ref ) ;
    }

    /** Everything to show about a colour id (paint name or "mix:N"); empty if unknown. */
    public Optional<ColorInfo> describe( String id ) {
        if( id == null ) return Optional.empty() ;
        ColorRef ref = ColorRef.of( id ) ;
        Mix      mix = ref instanceof ColorRef.MixRef ? palette.mix( id ).orElse( null ) : null ;
        return resolve( ref ).map( c -> new ColorInfo( ref, displayName( ref ), c, mix ) ) ;
    }

    /** Resolves colours for this palette's mixes. */
    public ColorResolver getResolver() {
        return resolver ;
    }

    // ---------------- Selection ----------------

    /** Id of the selected colour, or null. */
    public String getSelection() {
        return selected ;
    }

    public Optional<PaletteColor> getSelectedPaint() {
        return findPaint( selected ) ;
    }

    /** The selected paint or mix. */
    public Optional<ColorInfo> getSelectedInfo() {
        return describe( selected ) ;
    }

    public void setSelection( String colorId ) {
        if( Objects.equals( colorId, selected ) ) return ;
        selected = colorId ;
        fire( new ModelEvent.SelectionChanged( colorId ) ) ;
    }

    // ---------------- Filter ----------------

    public WheelFilter getFilter() {
        return filter ;
    }

    public void setFilter( WheelFilter f ) {
        if( f.equals( filter ) ) return ;
        filter = f ;
        refreshMatching() ;
    }

    /** True if the colour passes the current filter (drawn at full strength). */
    public boolean matchesFilter( String colorId ) {
        return matching.contains( colorId ) ;
    }

    /** Ids of supply paints that pass the current filter. */
    public Set<String> getMatching() {
        return Collections.unmodifiableSet( matching ) ;
    }

    private void refreshMatching() {
        matching = filter.matchingNames( supply ) ;
        fire( new ModelEvent.FilterChanged( filter, matching.size() ) ) ;
    }

    // ---------------- Custom palette ----------------

    public CustomPalette getPalette()     { return palette ;     }
    public String        getPaletteName() { return cur().name ; }

    /** The file the palette was opened from or last saved to; null if never saved. */
    public File getPaletteFile() {
        return cur().file ;
    }

    /** True if the palette differs from what was last opened or saved. */
    public boolean isPaletteDirty() {
        return cur().dirty() ;
    }

    public boolean isInPalette( String colorId ) {
        return colorId != null && palette.contains( ColorRef.of( colorId ) ) ;
    }

    /** What the palette's members can reach by mixing. Recomputed on every palette change. */
    public Gamut getGamut() {
        return gamut ;
    }

    /** Wheel positions of the palette members that resolve to a known colour. */
    public List<WheelPoint> paletteWheelPoints() {
        return wheelPoints( palette ) ;
    }

    /** Undoable: adds the colour at the end of the palette. Does nothing if it is already a member. */
    public void addToPalette( ColorRef ref ) {
        editPalette( "Add " + displayName( ref ), p -> p.withAdded( ref ) ) ;
    }

    /** Undoable: removes the colour from the palette. Does nothing if it is not a member. */
    public void removeFromPalette( ColorRef ref ) {
        editPalette( "Remove " + displayName( ref ), p -> p.withRemoved( ref ) ) ;
    }

    /** Undoable: empties the palette (members and mixes), keeping its name and file. Does nothing if it is empty. */
    public void clearPalette() {
        editPalette( "Clear palette", p -> CustomPalette.EMPTY ) ;
    }

    /** Undoable: moves a member within the insertion order. */
    public void movePaletteMember( int from, int to ) {
        if( from < 0 || from >= palette.size() ) return ;
        editPalette( "Move " + displayName( palette.members().get( from ) ), p -> p.withMoved( from, to ) ) ;
    }

    /** Name to show for a colour: a paint's name, a mix's given name. */
    public String displayName( ColorRef ref ) {
        if( ref instanceof ColorRef.MixRef ) return palette.mix( ref.id() ).map( Mix::name ).orElse( ref.id() ) ;
        return ref.id() ;
    }

    /**
     * Replaces the palette wholesale and fires the events. For commands
     * only: use the undoable methods above to edit the palette.
     */
    public void applyPalette( CustomPalette p ) {
        boolean wasDirty = isPaletteDirty() ;
        palette  = p ;
        cur().value = p ;
        resolver = newResolver( p ) ;
        gamut    = computeGamut( p ) ;
        if( selected != null && describe( selected ).isEmpty() ) setSelection( null ) ;   // e.g. a mix undone away
        fire( new ModelEvent.PaletteChanged( p ) ) ;
        if( wasDirty != isPaletteDirty() ) fireDocument() ;
        dropUnresolvedIngredients() ;
        refreshLiveMix() ;
    }

    /**
     * Starts working on a palette just created or read from a file. It
     * counts as saved, and the undo history is cleared.
     *
     * @param file null for a new, never-saved palette
     */
    public void loadPalette( CustomPalette p, String name, File file ) {
        OpenPalette o = cur() ;
        o.saved = p ;
        o.name  = ( name == null || name.isBlank() ) ? UNTITLED : name ;
        o.file  = file ;
        applyPalette( p ) ;
        o.commands.clear() ;
        fireDocument() ;
    }

    /** Records that the current palette was written to this file under this name. */
    public void paletteSaved( String name, File file ) {
        paletteSaved( active, name, file ) ;
    }

    /** Records that open palette {@code index} was written to this file under this name. */
    public void paletteSaved( int index, String name, File file ) {
        OpenPalette o = open.get( index ) ;
        o.saved = o.value ;
        o.name  = name ;
        o.file  = file ;
        fireDocument() ;
    }

    // ---------------- Open palettes (tabs) ----------------

    /**
     * One open palette as the tabs show it.
     *
     * @param file  null if never saved
     * @param dirty true if it differs from what was last opened or saved
     */
    public record OpenPaletteInfo( CustomPalette palette, String name, File file, boolean dirty ) {}

    /** A palette to open, as read from a file. @param file null for a new one */
    public record PaletteContent( CustomPalette palette, String name, File file ) {}

    /** Every open palette, in tab order. There is always at least one. */
    public List<OpenPaletteInfo> getOpenPalettes() {
        List<OpenPaletteInfo> out = new ArrayList<>() ;
        for( OpenPalette o : open ) out.add( o.info() ) ;
        return out ;
    }

    public OpenPaletteInfo getOpenPalette( int index ) {
        return open.get( index ).info() ;
    }

    /** The index of the active palette: the one every palette command and view uses. */
    public int getActivePaletteIndex() {
        return active ;
    }

    /** The open palette read from this file, or −1. */
    public int findOpenPalette( File file ) {
        if( file == null ) return -1 ;
        for( int i = 0; i < open.size(); i++ ) {
            File f = open.get( i ).file ;
            if( f != null && f.getAbsoluteFile().equals( file.getAbsoluteFile() ) ) return i ;
        }
        return -1 ;
    }

    /**
     * Makes another open palette the active one. Its colours, gamut, mixes
     * and undo history take over everywhere. Mixes belong to their palette,
     * so references to the previous palette's mixes are dropped from the
     * mixing pane and the search results; paints stay.
     */
    public void activatePalette( int index ) {
        if( index < 0 || index >= open.size() || index == active ) return ;
        active = index ;
        showActivePalette() ;
    }

    /**
     * Opens a palette in a new tab and makes it active. An untouched,
     * empty "Untitled" tab is reused instead of left behind. It counts as
     * saved and starts with no undo history.
     *
     * @return its index
     */
    public int openPalette( CustomPalette p, String name, File file ) {
        OpenPalette c = cur() ;
        boolean reuse = c.file == null && c.value.equals( CustomPalette.EMPTY ) && !c.dirty() && !c.commands.canUndo() ;
        if( !reuse ) {
            open.add( new OpenPalette() ) ;
            active = open.size() - 1 ;
            showActivePalette() ;
        }
        loadPalette( p, name, file ) ;
        return active ;
    }

    /**
     * Closes an open palette (ask about unsaved changes first). Closing the
     * last one leaves a new, empty one. If it was active, its neighbour
     * becomes active.
     */
    public void closePalette( int index ) {
        if( index < 0 || index >= open.size() ) return ;
        if( open.size() == 1 ) {
            open.set( 0, new OpenPalette() ) ;
            active = 0 ;
            showActivePalette() ;
            return ;
        }
        boolean wasActive = index == active ;
        open.remove( index ) ;
        if( index < active ) active-- ;
        else if( wasActive ) active = Math.min( index, open.size() - 1 ) ;
        if( wasActive ) showActivePalette() ;
        else fireDocument() ;
    }

    /**
     * Replaces every open palette (e.g. from a session): each counts as
     * saved, with no undo history. An empty list leaves one new, empty one.
     */
    public void replaceOpenPalettes( List<PaletteContent> palettes, int activeIndex ) {
        open.clear() ;
        for( PaletteContent c : palettes ) {
            OpenPalette o = new OpenPalette() ;
            o.value = o.saved = c.palette() ;
            o.name  = c.name() == null || c.name().isBlank() ? UNTITLED : c.name() ;
            o.file  = c.file() ;
            open.add( o ) ;
        }
        if( open.isEmpty() ) open.add( new OpenPalette() ) ;
        active = Math.max( 0, Math.min( activeIndex, open.size() - 1 ) ) ;
        showActivePalette() ;
    }

    /** After the active palette changed to another one: show it everywhere. */
    private void showActivePalette() {
        dropMixReferences() ;
        CustomPalette p = cur().value ;
        palette  = p ;
        resolver = newResolver( p ) ;
        gamut    = computeGamut( p ) ;
        if( selected != null && ( ColorRef.of( selected ) instanceof ColorRef.MixRef || describe( selected ).isEmpty() ) ) {
            setSelection( null ) ;
        }
        fire( new ModelEvent.PaletteChanged( p ) ) ;
        fireDocument() ;
        fire( commands().currentState() ) ;
        refreshLiveMix() ;
        fireSearch() ;
    }

    /** Takes out references to the (previous) palette's mixes: their ids mean other mixes in another palette. */
    private void dropMixReferences() {
        MixingState kept = mixing.editing( null ) ;
        for( Ingredient i : mixing.ingredients() ) {
            if( i.ref() instanceof ColorRef.MixRef ) kept = kept.withRemoved( i.ref() ) ;
        }
        mixing = kept ;
        searchResults = searchResults.stream().filter( r -> !usesMix( r.recipe() ) ).toList() ;
        if( beforeSearch != null && usesMix( beforeSearch.ingredients() ) ) beforeSearch = null ;
        if( lastFilled   != null && usesMix( lastFilled.ingredients() ) )   lastFilled   = null ;
    }

    private static boolean usesMix( List<Ingredient> recipe ) {
        for( Ingredient i : recipe ) if( i.ref() instanceof ColorRef.MixRef ) return true ;
        return false ;
    }

    private OpenPalette cur() {
        return open.get( active ) ;
    }

    private CommandStack commands() {
        return cur().commands ;
    }

    /** One open palette: its value, the value last saved, its name and file, and its undo history. */
    private final class OpenPalette {
        CustomPalette value = CustomPalette.EMPTY ;
        CustomPalette saved = CustomPalette.EMPTY ;
        String        name  = UNTITLED ;
        File          file  = null ;
        final CommandStack commands = new CommandStack( StudioModel.this::fire ) ;

        boolean dirty() {
            return !value.equals( saved ) ;
        }

        OpenPaletteInfo info() {
            return new OpenPaletteInfo( value, name, file, dirty() ) ;
        }
    }

    /**
     * Undoable, one step: adds these colours at the end of the palette, in
     * order, skipping members already there. Does nothing if all are members.
     */
    public void addAllToPalette( List<ColorRef> refs, String commandName ) {
        editPalette( commandName, p -> {
            for( ColorRef r : refs ) p = p.withAdded( r ) ;
            return p ;
        } ) ;
    }

    /**
     * Opens a new, unsaved palette (in a new tab) with this name holding
     * these colours. Adding the colours is one undo step, so the palette
     * counts as unsaved.
     */
    public void startNewPalette( String name, List<ColorRef> refs, String commandName ) {
        openPalette( CustomPalette.EMPTY, name, null ) ;
        addAllToPalette( refs, commandName ) ;
    }

    /** Makes open palette {@code index} active, then adds these colours to it as one undo step. */
    public void addAllToPalette( int index, List<ColorRef> refs, String commandName ) {
        activatePalette( index ) ;
        addAllToPalette( refs, commandName ) ;
    }

    /** Every supply paint, as a candidate for the palette optimiser (marked in-palette if it is). */
    public List<OptimalMixSearch.Candidate> supplyCandidates() {
        List<OptimalMixSearch.Candidate> pool = new ArrayList<>() ;
        for( PaletteColor p : supply.getAll() ) {
            ColorRef ref = ColorRef.of( p.getName() ) ;
            resolve( ref ).ifPresent( c -> pool.add( new OptimalMixSearch.Candidate( ref, c, palette.contains( ref ) ) ) ) ;
        }
        return pool ;
    }

    /** The palette's paints (not its mixes), as starting colours for the palette optimiser. */
    public List<OptimalMixSearch.Candidate> palettePaintCandidates() {
        List<OptimalMixSearch.Candidate> out = new ArrayList<>() ;
        for( ColorRef ref : palette.members() ) {
            if( ref instanceof ColorRef.PaintRef ) {
                resolve( ref ).ifPresent( c -> out.add( new OptimalMixSearch.Candidate( ref, c, true ) ) ) ;
            }
        }
        return out ;
    }

    /** A palette optimiser with the mixing pane's model and the search's recipe settings (up to 3 colours, water). */
    public PaletteOptimiser newPaletteOptimiser() {
        return new PaletteOptimiser( getMixingModel(), searchSettings.withMaxColours( 3 ).toSearch() ) ;
    }

    private void editPalette( String commandName, UnaryOperator<CustomPalette> edit ) {
        CustomPalette after = edit.apply( palette ) ;
        if( !after.equals( palette ) ) {
            commands().execute( new PaletteEditCommand( this, commandName, palette, after ) ) ;
        }
    }

    private void fireDocument() {
        fire( new ModelEvent.PaletteDocumentChanged( cur().name, cur().file, isPaletteDirty() ) ) ;
        fire( new ModelEvent.OpenPalettesChanged( open.size(), active ) ) ;
    }

    private Gamut computeGamut( CustomPalette p ) {
        return Gamut.of( wheelPoints( p ) ) ;
    }

    private List<WheelPoint> wheelPoints( CustomPalette p ) {
        List<WheelPoint> pts = new ArrayList<>() ;
        for( ColorRef ref : p.members() ) {
            resolver.resolve( ref ).ifPresent( c -> pts.add( c.wheelPoint() ) ) ;
        }
        return pts ;
    }

    private ColorResolver newResolver( CustomPalette p ) {
        return new ColorResolver( this::findPaint, p.mixes() ) ;
    }

    // ---------------- Mixing pane ----------------

    public MixingState getMixing() {
        return mixing ;
    }

    /** The live mix's colour at the pane's strength; empty while the pane is empty. */
    public Optional<ResolvedColor> getLiveMix() {
        return Optional.ofNullable( live ) ;
    }

    /** The live mix straight from the tube, before any water; empty while the pane is empty. */
    public Optional<ResolvedColor> getLiveMixFull() {
        return Optional.ofNullable( liveFull ) ;
    }

    public MixingModel getMixingModel() {
        return MixingModels.byId( mixing.modelId() ) ;
    }

    public void setMixing( MixingState state ) {
        if( state.equals( mixing ) ) return ;
        mixing = state ;
        refreshLiveMix() ;
    }

    /**
     * Adds one part of a colour to the pane (a new well, or one more part).
     *
     * @return false if it couldn't be added: unknown colour, or no free well
     */
    public boolean addToMix( ColorRef ref ) {
        if( resolve( ref ).isEmpty() ) return false ;
        MixingState after = mixing.withAdded( ref ) ;
        if( after.equals( mixing ) ) return false ;
        startNewCase() ;
        setMixing( after ) ;
        return true ;
    }

    /**
     * Takes a colour out of the pane, all its parts. Like the well's ×, this
     * is tuning the mix, not a new case: the target stays.
     *
     * @return false if it wasn't in the pane
     */
    public boolean removeFromMix( ColorRef ref ) {
        if( mixing.indexOf( ref ) < 0 ) return false ;
        setMixing( mixing.withRemoved( ref ) ) ;
        return true ;
    }

    /** True if the colour is in one of the pane's wells. */
    public boolean isInMix( String id ) {
        return id != null && mixing.indexOf( ColorRef.of( id ) ) >= 0 ;
    }

    /** Empties the wells. Starts a new case, so the target goes too. */
    public void clearMixing() {
        startNewCase() ;
        setMixing( mixing.cleared() ) ;
    }

    /**
     * Adding a colour by hand, clearing the pane or loading a saved mix
     * starts a new case: the target, the search results and the mix to go
     * back to no longer apply. Tuning parts, strength, name or model doesn't.
     */
    // ---------------- Reference image ----------------

    public Optional<ImageState> getImageState() {
        return Optional.ofNullable( image ) ;
    }

    /** The image's pixels in use (cropped, if the image has a crop), once loaded. */
    public Optional<ImageDocument> getImageDocument() {
        return Optional.ofNullable( imageDoc ) ;
    }

    /** All of the file's pixels, ignoring the crop (e.g. to choose a new crop), once loaded. */
    public Optional<ImageDocument> getFullImageDocument() {
        return Optional.ofNullable( imageFull ) ;
    }

    public Optional<ImageSample> getImageSample() {
        return Optional.ofNullable( imageSample ) ;
    }

    /**
     * Makes this file the reference image (the sample is cleared). Its pixels
     * arrive later through {@link #imageLoaded}: the UI loads them.
     */
    public void openImage( File file ) {
        restoreImage( image != null ? new ImageState( file, image.valueView(), image.valueStudy(), image.grid(), null,
                                                      image.lineSketch(), null )
                                    : new ImageState( file, false, null ) ) ;
    }

    /** Puts back an image state as it was (e.g. from a session); the pixels load afterwards. */
    public void restoreImage( ImageState state ) {
        image       = state ;
        imageDoc    = null ;
        imageFull   = null ;
        imageSample = null ;
        fire( new ModelEvent.ImageChanged( image, null ) ) ;
        fire( new ModelEvent.ImageSampleChanged( null ) ) ;
    }

    /** The image's pixels have loaded (ignored if another image was chosen meanwhile). */
    public void imageLoaded( ImageDocument doc ) {
        if( image == null || doc.source() == null
            || !doc.source().getAbsoluteFile().equals( image.path().getAbsoluteFile() ) ) {
            return ;
        }
        imageFull = doc ;
        ImageState.Crop c = image.crop() ;
        if( c != null && ( !c.fits( doc.width(), doc.height() ) || c.isWhole( doc.width(), doc.height() ) ) ) {
            image = image.withCrop( null ) ;   // the file changed size since the crop was made (or the crop is the whole of it)
            c     = null ;
        }
        imageDoc = c == null ? doc : doc.cropped( c.x(), c.y(), c.width(), c.height() ) ;
        ImageState.Pixel p = image.sample() ;
        imageSample = p != null && imageDoc.contains( p.x(), p.y() ) ? readSample( p.x(), p.y() ) : null ;
        if( p != null && imageSample == null ) image = image.withSample( null ) ;
        fire( new ModelEvent.ImageChanged( image, imageDoc ) ) ;
        fire( new ModelEvent.ImageSampleChanged( imageSample ) ) ;
    }

    /**
     * The image's pixels were saved to a file (Save image / Save image as,
     * or a crop applied to the file): that file and those pixels become the
     * reference image, uncropped (the pixels written were already the
     * cropped ones). The value view and the sample position are kept; the
     * sample is re-read from the new pixels. The target is not changed.
     */
    public void replaceImage( ImageDocument doc ) {
        if( image == null || doc.source() == null ) return ;
        image = image.withPath( doc.source() ).withCrop( null ) ;
        imageLoaded( doc ) ;
    }

    public void clearImage() {
        if( image == null ) return ;
        image       = null ;
        imageDoc    = null ;
        imageFull   = null ;
        imageSample = null ;
        fire( new ModelEvent.ImageChanged( null, null ) ) ;
        fire( new ModelEvent.ImageSampleChanged( null ) ) ;
    }

    public void setValueView( boolean on ) {
        if( image == null || image.valueView() == on ) return ;
        image = image.withValueView( on ) ;
        fire( new ModelEvent.ImageChanged( image, imageDoc ) ) ;
    }

    /**
     * Crops the image to this rectangle of the file's pixels, or uncrops it
     * (null, or the whole image). Logical: the file is unchanged. Needs the
     * pixels loaded. The sample stays on the same pixel of the file if that
     * is still inside, and is cleared otherwise.
     */
    public void setImageCrop( ImageState.Crop crop ) {
        if( image == null || imageFull == null ) return ;
        if( crop != null && crop.isWhole( imageFull.width(), imageFull.height() ) ) crop = null ;
        if( java.util.Objects.equals( image.crop(), crop ) ) return ;
        if( crop != null && !crop.fits( imageFull.width(), imageFull.height() ) )
            throw new IllegalArgumentException( "crop outside the image: " + crop ) ;

        ImageState.Crop was = image.crop() ;
        int dx = ( was == null ? 0 : was.x() ) - ( crop == null ? 0 : crop.x() ) ;
        int dy = ( was == null ? 0 : was.y() ) - ( crop == null ? 0 : crop.y() ) ;
        image    = image.withCrop( crop ) ;
        imageDoc = crop == null ? imageFull : imageFull.cropped( crop.x(), crop.y(), crop.width(), crop.height() ) ;
        ImageState.Pixel p = image.sample() ;
        if( p != null ) {
            ImageState.Pixel moved = new ImageState.Pixel( p.x() + dx, p.y() + dy ) ;
            image = image.withSample( imageDoc.contains( moved.x(), moved.y() ) ? moved : null ) ;
        }
        p = image.sample() ;
        imageSample = p == null ? null : readSample( p.x(), p.y() ) ;
        fire( new ModelEvent.ImageChanged( image, imageDoc ) ) ;
        fire( new ModelEvent.ImageSampleChanged( imageSample ) ) ;
    }

    /**
     * Shows the image as line art with this much detail
     * ({@link com.sandy.scratchpad.colorstudio.image.filter.LineSketch#MIN_DETAIL}–{@link
     * com.sandy.scratchpad.colorstudio.image.filter.LineSketch#MAX_DETAIL}), or not (0).
     * A view: the eyedropper still reads the image's colours.
     */
    public void setLineSketch( int detail ) {
        if( detail != 0 && ( detail < com.sandy.scratchpad.colorstudio.image.filter.LineSketch.MIN_DETAIL
                             || detail > com.sandy.scratchpad.colorstudio.image.filter.LineSketch.MAX_DETAIL ) ) {
            throw new IllegalArgumentException( "detail: " + detail ) ;
        }
        if( image == null || image.lineSketch() == detail ) return ;
        image = image.withLineSketch( detail ) ;
        fire( new ModelEvent.ImageChanged( image, imageDoc ) ) ;
    }

    /** Shows or hides the grid over the image. Needs an image. */
    public void setImageGrid( boolean grid ) {
        if( image == null || image.grid() == grid ) return ;
        image = image.withGrid( grid ) ;
        fire( new ModelEvent.ImageChanged( image, imageDoc ) ) ;
    }

    /**
     * Turns the value study on with this many values (2–9), or off (0). While
     * it is on, the eyedropper reads the median colour of the value group
     * under it, so the sample is read again. The target doesn't change.
     */
    public void setValueStudy( int levels ) {
        if( levels != 0 && ( levels < 2 || levels > 9 ) ) throw new IllegalArgumentException( "levels: " + levels ) ;
        if( image == null || image.valueStudy() == levels ) return ;
        image = image.withValueStudy( levels ) ;
        fire( new ModelEvent.ImageChanged( image, imageDoc ) ) ;
        if( imageSample != null && imageDoc != null ) {
            imageSample = readSample( imageSample.x(), imageSample.y() ) ;
            fire( new ModelEvent.ImageSampleChanged( imageSample ) ) ;
        }
    }

    /** The colour at a pixel: its value group's median while the study is on, else the 5×5 average. */
    private ImageSample readSample( int x, int y ) {
        if( !image.studyOn() ) return new ImageSample( x, y, imageDoc.sample( x, y ) ) ;
        ValueStudy s = imageDoc.studyFor( image.valueStudy() ) ;
        int i = s.groupIndexAt( x, y ) ;
        int rgb = s.groups().get( i ).rgb() ;
        int n = s.groups().size() ;
        String name = ValueStudy.groupNames( n ).get( i ) + ( n > 5 ? "" : " (" + ( i + 1 ) + " of " + n + ")" ) ;
        return new ImageSample( x, y, new RgbColor( ( rgb >> 16 ) & 0xFF, ( rgb >> 8 ) & 0xFF, rgb & 0xFF ), name ) ;
    }

    /** Samples the image at (x, y), clamped to the image. Needs the pixels loaded. */
    public void sampleImage( int x, int y ) {
        if( imageDoc == null ) return ;
        int cx = Math.max( 0, Math.min( imageDoc.width()  - 1, x ) ) ;
        int cy = Math.max( 0, Math.min( imageDoc.height() - 1, y ) ) ;
        if( imageSample != null && imageSample.x() == cx && imageSample.y() == cy ) return ;
        imageSample = readSample( cx, cy ) ;
        image = image.withSample( new ImageState.Pixel( cx, cy ) ) ;
        fire( new ModelEvent.ImageSampleChanged( imageSample ) ) ;
    }

    /** Makes the current sample the target (which starts a search). */
    public boolean matchSample() {
        if( imageSample == null ) return false ;
        setTarget( Target.ofImage( imageSample.rgb(), imageSample.x(), imageSample.y(), imageSample.valueGroup() ) ) ;
        return true ;
    }

    /** The closest colour to rgb, and how far it is (ΔE × 100). */
    public record Nearest( String id, String name, RgbColor rgb, double deltaE ) {}

    /** The supply paint closest to rgb. */
    public Optional<Nearest> nearestSupplyPaint( RgbColor rgb ) {
        List<String> ids = new ArrayList<>() ;
        for( PaletteColor p : supply.getAll() ) ids.add( p.getName() ) ;
        return nearest( rgb, ids ) ;
    }

    /** The custom palette colour (paint or mix) closest to rgb. */
    public Optional<Nearest> nearestPaletteColour( RgbColor rgb ) {
        List<String> ids = new ArrayList<>() ;
        for( ColorRef ref : palette.members() ) ids.add( ref.id() ) ;
        return nearest( rgb, ids ) ;
    }

    private Optional<Nearest> nearest( RgbColor rgb, List<String> ids ) {
        double[] want = OkLab.of( rgb ) ;
        Nearest best = null ;
        for( String id : ids ) {
            ResolvedColor c = resolve( ColorRef.of( id ) ).orElse( null ) ;
            if( c == null ) continue ;
            double d = OkLab.display( OkLab.deltaE( want, OkLab.of( c.rgb() ) ) ) ;
            if( best == null || d < best.deltaE() ) best = new Nearest( id, displayName( ColorRef.of( id ) ), c.rgb(), d ) ;
        }
        return Optional.ofNullable( best ) ;
    }

    // ---------------- Sessions ----------------

    /**
     * Puts back a saved session's working state, after its palette has been
     * loaded. Unlike the usual setters this doesn't start a new case or a
     * search: the pane comes back exactly as it was saved, target and all.
     * Ingredients that no longer resolve (a mix missing from the palette) are
     * dropped.
     */
    public void restoreSession( MixingState mix, Target t, SearchSettings search,
                                ViewSettings v, WheelFilter f, String selection ) {
        restoreSession( mix, t, search, v, f, selection, List.of(), null, null ) ;
    }

    /**
     * As above, also bringing back the last search: its recipes (their
     * colours worked out again; ones that no longer resolve are dropped) and
     * what "Mix before search" would put back.
     */
    public void restoreSession( MixingState mix, Target t, SearchSettings search,
                                ViewSettings v, WheelFilter f, String selection,
                                List<SavedResult> results, MixingState before, MixingState filled ) {
        restoring = true ;
        try {
            beforeSearch  = null ;
            lastFilled    = null ;
            searchResults = List.of() ;
            setView( v ) ;
            setFilter( f ) ;
            setSearchSettings( search ) ;
            mixing = mix ;
            dropUnresolvedIngredients() ;
            refreshLiveMix() ;
            setTarget( t ) ;
            List<OptimalMixSearch.Result> back = new ArrayList<>() ;
            for( SavedResult r : t == null ? List.<SavedResult>of() : results ) {
                resolver.mix( r.recipe(), getMixingModel() ).ifPresent( c -> back.add(
                        new OptimalMixSearch.Result( r.recipe(), r.strength(), Dilution.dilute( c, r.strength() ),
                                                     r.deltaE(), r.cost() ) ) ) ;
            }
            searchResults = List.copyOf( back ) ;
            beforeSearch  = before ;
            lastFilled    = filled ;
            setSelection( selection != null && describe( selection ).isPresent() ? selection : null ) ;
            fireSearch() ;
        }
        finally {
            restoring = false ;
        }
    }

    /** A search result as a session keeps it: the colour is worked out again on restore. */
    public record SavedResult( List<Ingredient> recipe, double strength, double deltaE, double cost ) {}

    /** What "Mix before search" would put back, if anything. */
    public Optional<MixingState> getMixBeforeSearch() {
        return Optional.ofNullable( beforeSearch ) ;
    }

    /** What the last search result put in the pane, if anything. */
    public Optional<MixingState> getLastSearchFill() {
        return Optional.ofNullable( lastFilled ) ;
    }

    /** True while {@link #restoreSession} runs: listeners shouldn't react as if the user did it (no auto-search). */
    public boolean isRestoring() {
        return restoring ;
    }

    private void startNewCase() {
        boolean searchState = !searchResults.isEmpty() || beforeSearch != null ;
        beforeSearch  = null ;
        lastFilled    = null ;
        searchResults = List.of() ;
        setTarget( null ) ;
        if( searchState ) fireSearch() ;
    }

    /** True if the colour can go into the pane now. */
    public boolean canAddToMix( String id ) {
        if( id == null || describe( id ).isEmpty() ) return false ;
        return !mixing.isFull() || mixing.indexOf( ColorRef.of( id ) ) >= 0 ;
    }

    /** Puts a saved mix's recipe, name and model into the pane, to adjust it or use it as a start. */
    public void loadMixIntoPane( String mixId ) {
        // An automatic name is left blank, so it follows the recipe as it is edited
        if( palette.mix( mixId ).isPresent() ) startNewCase() ;
        palette.mix( mixId ).ifPresent( m -> setMixing( new MixingState( m.recipe(), hasAutoName( m ) ? "" : m.name(),
                                                                         m.modelId(), m.strength(), m.id() ) ) ) ;
    }

    /** The name the live mix will get: the typed one, or one made from the recipe. */
    public String liveMixName() {
        if( !mixing.name().isBlank() ) return mixing.name().trim() ;
        String auto = autoMixName( mixing.ingredients() ) ;
        return mixing.strength() < 1 ? auto + " (" + Math.round( mixing.strength() * 100 ) + "%)" : auto ;
    }

    /** The saved mix the pane is editing, if any. */
    public Optional<Mix> getEditedMix() {
        return mixing.editingMixId() == null ? Optional.empty() : palette.mix( mixing.editingMixId() ) ;
    }

    /**
     * The edited mix as the pane would save it (same id), or empty if not
     * editing, the pane is empty, or the recipe uses the mix itself.
     */
    private Optional<Mix> editedMixFromPane() {
        if( live == null || whyCannotUpdate() != null ) return Optional.empty() ;
        return getEditedMix().map( m -> new Mix( m.id(), liveMixName(), mixing.modelId(), mixing.ingredients(), mixing.strength() ) ) ;
    }

    /** True if the pane differs from the saved mix it is editing (name, recipe, strength or model). */
    public boolean editedMixChanged() {
        Optional<Mix> m = getEditedMix() ;
        if( m.isEmpty() || live == null ) return false ;
        return !m.get().name().equals( liveMixName() ) || !m.get().modelId().equals( mixing.modelId() )
               || !m.get().recipe().equals( mixing.ingredients() ) || m.get().strength() != mixing.strength() ;
    }

    /** Why the edited mix can't be updated now, or null if it can (or there's nothing to update). */
    public String whyCannotUpdate() {
        Optional<Mix> m = getEditedMix() ;
        if( m.isEmpty() || live == null ) return null ;
        if( palette.dependsOn( mixing.ingredients(), m.get().id() ) ) {
            return "The recipe uses \"" + m.get().name() + "\" itself, so it can't replace it. Save it as a new mix instead." ;
        }
        return null ;
    }

    /**
     * Undoable, one step: writes the pane (name, recipe, strength, model)
     * into the saved mix it is editing, adding any missing sources. Mixes
     * built on it change with it.
     *
     * @return false if not editing, nothing changed, or the recipe would use the mix itself
     */
    public boolean updateEditedMix() {
        Optional<Mix> after = editedMixFromPane() ;
        if( after.isEmpty() || !editedMixChanged() ) return false ;
        Mix before = palette.mix( after.get().id() ).get() ;
        String name = "Update mix " + after.get().name() ;
        if( !before.name().equals( after.get().name() ) && before.recipe().equals( after.get().recipe() )
            && before.strength() == after.get().strength() && before.modelId().equals( after.get().modelId() ) ) {
            name = "Rename mix " + before.name() + " to " + after.get().name() ;
        }
        commands().execute( new PaletteEditCommand( this, name, palette, palette.withMixReplaced( after.get() ) ) ) ;
        return true ;
    }

    /**
     * Undoable: gives the mix the pane is editing the name typed in the pane,
     * leaving any other unsaved changes (parts, strength, model) pending. A
     * blank name goes back to the one made from the saved mix's recipe.
     *
     * @return false if not editing a mix or the name is unchanged
     */
    public boolean renameEditedMix() {
        Optional<Mix> m = getEditedMix() ;
        if( m.isEmpty() ) return false ;
        String typed = mixing.name().trim() ;
        String name  = typed.isEmpty() ? autoNameOf( m.get() ) : typed ;
        if( name.equals( m.get().name() ) ) return false ;
        renameMix( m.get().id(), name ) ;
        setMixing( mixing.withName( typed ) ) ;   // blank stays blank, so the name keeps following the recipe
        return true ;
    }

    /** Undoable: renames a saved mix. Does nothing for a blank or unchanged name. */
    public void renameMix( String mixId, String newName ) {
        Optional<Mix> m = palette.mix( mixId ) ;
        if( m.isEmpty() || newName == null || newName.isBlank() || newName.trim().equals( m.get().name() ) ) return ;
        Mix renamed = new Mix( m.get().id(), newName.trim(), m.get().modelId(), m.get().recipe(), m.get().strength() ) ;
        commands().execute( new PaletteEditCommand( this, "Rename mix " + m.get().name() + " to " + renamed.name(),
                                                  palette, palette.withMixReplaced( renamed ) ) ) ;
        if( mixId.equals( mixing.editingMixId() ) ) setMixing( mixing.withName( renamed.name() ) ) ;
    }

    /** A palette mix that makes the same colour as the live mix, if there is one. */
    public Optional<Mix> liveMixInPalette() {
        if( mixing.isEmpty() ) return Optional.empty() ;
        return palette.findSameRecipe( mixing.ingredients(), mixing.modelId(), mixing.strength() ) ;
    }

    /** The live mix's sources that "Add to palette" would add too. */
    public List<ColorRef> liveMixMissingSources() {
        return palette.missingSources( mixing.ingredients() ) ;
    }

    /** Two-level explanation of the live mix; empty while there is none. */
    public Optional<MixExplainer.Explanation> explainLiveMix() {
        if( live == null ) return Optional.empty() ;
        return Optional.of( MixExplainer.explain( mixing.ingredients(), liveFull, live, mixing.strength(),
                                                  getMixingModel(), resolver, this::displayName ) ) ;
    }

    /**
     * Undoable, one step: adds the live mix to the palette as a new mix,
     * with any of its sources that are not members yet. Selects the new mix.
     *
     * @return the new mix's id, or null if there is no live mix or it is already in the palette
     */
    public String addLiveMixToPalette() {
        if( live == null || liveMixInPalette().isPresent() ) return null ;   // no two mixes with the same recipe
        int  sources = liveMixMissingSources().size() ;
        Mix  mix     = new Mix( palette.nextMixId(), uniqueMixName( liveMixName() ), mixing.modelId(), mixing.ingredients(), mixing.strength() ) ;
        String name  = "Add mix " + mix.name() + ( sources > 0 ? " (+" + sources + ( sources == 1 ? " source)" : " sources)" ) : "" ) ;
        commands().execute( new PaletteEditCommand( this, name, palette, palette.withMix( mix ) ) ) ;
        setMixing( mixing.withName( hasAutoName( mix ) ? "" : mix.name() ).editing( mix.id() ) ) ;   // the pane now edits what it saved
        setSelection( mix.id() ) ;
        return mix.id() ;
    }

    /** The name, or "name (2)", "name (3)", … if a saved mix already has it. */
    private String uniqueMixName( String name ) {
        java.util.Set<String> taken = new java.util.HashSet<>() ;
        for( Mix m : palette.mixList() ) taken.add( m.name() ) ;
        if( !taken.contains( name ) ) return name ;
        for( int n = 2; ; n++ ) {
            if( !taken.contains( name + " (" + n + ")" ) ) return name + " (" + n + ")" ;
        }
    }

    /** Asks the wheel to point out a position briefly. */
    // ---------------- Target and optimal-mix search ----------------

    public Optional<Target> getTarget() {
        return Optional.ofNullable( target ) ;
    }

    /** null clears the target. Earlier search results no longer apply. */
    public void setTarget( Target t ) {
        if( Objects.equals( t, target ) ) return ;
        target = t ;
        fire( new ModelEvent.TargetChanged( target ) ) ;
        if( t != null ) {
            followingTarget = true ;   // a slice clamped short of a very light or dark target mustn't change it
            try     { setView( view.withSliceLightness( t.placement().lightness() ) ) ; }
            finally { followingTarget = false ; }
        }
        if( !searchResults.isEmpty() ) {
            searchResults = List.of() ;
            fireSearch() ;
        }
    }

    /** Keeps the target's r and θ, at a new lightness. */
    public void setTargetLightness( double lightness ) {
        if( target != null ) setTarget( target.withLightness( lightness ) ) ;
    }

    /** Lightness for the next wheel pick: the slice's, which follows the target's. */
    public double nextPickLightness() {
        return view.sliceLightness() ;
    }

    /** ΔE × 100 between the live mix and the target, if there are both. */
    public Optional<Double> liveMixDelta() {
        if( target == null || live == null ) return Optional.empty() ;
        return Optional.of( OkLab.display( OkLab.deltaE( live.rgb(), target.rgb() ) ) ) ;
    }

    public SearchSettings getSearchSettings() {
        return searchSettings ;
    }

    public void setSearchSettings( SearchSettings s ) {
        if( s.equals( searchSettings ) ) return ;
        searchSettings = s ;
        fireSearch() ;
    }

    /**
     * A search for the current target, ready to run (on any thread): every
     * supply paint and every mix in the palette, with the pane's mixing model.
     */
    public Optional<OptimalMixSearch> newSearch() {
        if( target == null ) return Optional.empty() ;
        return Optional.of( new OptimalMixSearch( getMixingModel(), searchPool(), searchSettings.toSearch() ) ) ;
    }

    List<OptimalMixSearch.Candidate> searchPool() {
        List<OptimalMixSearch.Candidate> pool = new ArrayList<>() ;
        for( PaletteColor p : supply.getAll() ) {
            ColorRef ref = ColorRef.of( p.getName() ) ;
            resolve( ref ).ifPresent( c -> pool.add( new OptimalMixSearch.Candidate( ref, c, palette.contains( ref ) ) ) ) ;
        }
        for( Mix m : palette.mixList() ) {
            resolve( m.ref() ).ifPresent( c -> pool.add( new OptimalMixSearch.Candidate( m.ref(), c, true ) ) ) ;
        }
        return pool ;
    }

    public List<OptimalMixSearch.Result> getSearchResults() {
        return searchResults ;
    }

    /** Keeps a finished search's results and fills the pane with the best one. */
    public void searchFinished( List<OptimalMixSearch.Result> results ) {
        searchResults = List.copyOf( results ) ;
        if( results.isEmpty() ) fireSearch() ;
        else                    applySearchResult( results.get( 0 ) ) ;
    }

    /**
     * Puts a search result in the mixing pane (a new, unsaved mix). What the
     * pane held before the first result can be brought back with
     * {@link #restoreMixBeforeSearch}.
     */
    public void applySearchResult( OptimalMixSearch.Result r ) {
        if( beforeSearch == null || !mixing.equals( lastFilled ) ) beforeSearch = mixing ;
        MixingState filled = new MixingState( r.recipe(), "", mixing.modelId(), r.strength(), null ) ;
        lastFilled = filled ;
        setMixing( filled ) ;
        fireSearch() ;
    }

    public boolean canRestoreMixBeforeSearch() {
        return beforeSearch != null ;
    }

    public void restoreMixBeforeSearch() {
        if( beforeSearch == null ) return ;
        MixingState back = beforeSearch ;
        beforeSearch = null ;
        lastFilled   = null ;
        setMixing( back ) ;
        fireSearch() ;
    }

    private void fireSearch() {
        fire( new ModelEvent.SearchChanged( searchSettings, searchResults, beforeSearch != null ) ) ;
    }

    public void requestLocate( WheelPoint p ) {
        fire( new ModelEvent.LocateRequested( p ) ) ;
    }

    /** True if the mix still has the name made from its recipe (the user didn't type one). */
    public boolean hasAutoName( Mix m ) {
        return m.name().equals( autoNameOf( m ) ) ;
    }

    private String autoNameOf( Mix m ) {
        String auto = autoMixName( m.recipe() ) ;
        if( m.strength() < 1 ) auto += " (" + Math.round( m.strength() * 100 ) + "%)" ;
        return auto ;
    }

    /** "Ultramarine + Burnt Sienna", "2 Ultramarine + 1 Burnt Sienna", or "Mix of 4 colours". */
    public String autoMixName( List<Ingredient> recipe ) {
        if( recipe.isEmpty() ) return "New mix" ;
        if( recipe.size() == 1 ) return displayName( recipe.get( 0 ).ref() ) ;
        if( recipe.size() > 3 ) return "Mix of " + recipe.size() + " colours" ;
        boolean equal = recipe.stream().allMatch( i -> i.parts() == recipe.get( 0 ).parts() ) ;
        List<String> bits = new ArrayList<>() ;
        for( Ingredient i : recipe ) bits.add( ( equal ? "" : i.parts() + " " ) + displayName( i.ref() ) ) ;
        return String.join( " + ", bits ) ;
    }

    /** Wells whose colour no longer exists (e.g. a mix undone away) are emptied. */
    private void dropUnresolvedIngredients() {
        MixingState kept = mixing ;
        if( kept.editingMixId() != null && palette.mix( kept.editingMixId() ).isEmpty() ) kept = kept.editing( null ) ;
        for( Ingredient i : mixing.ingredients() ) {
            if( resolver.resolve( i.ref() ).isEmpty() ) kept = kept.withRemoved( i.ref() ) ;
        }
        mixing = kept ;
    }

    private void refreshLiveMix() {
        liveFull = resolver.mix( mixing.ingredients(), getMixingModel() ).orElse( null ) ;
        live     = liveFull == null ? null : Dilution.dilute( liveFull, mixing.strength() ) ;
        fire( new ModelEvent.MixingChanged( mixing, live ) ) ;
    }

    // ---------------- View settings ----------------

    public ViewSettings getView() {
        return view ;
    }

    public void setView( ViewSettings v ) {
        if( v.equals( view ) ) return ;
        view = v ;
        fire( new ModelEvent.ViewChanged( v ) ) ;
        // The slice and the target share one lightness (unless the target is what moved the slice)
        if( !followingTarget && target != null && Math.abs( target.placement().lightness() - v.sliceLightness() ) > 1e-9 ) {
            setTargetLightness( v.sliceLightness() ) ;
        }
    }
}

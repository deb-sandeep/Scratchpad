package com.sandy.scratchpad.colorstudio.model;

import com.sandy.scratchpad.colorstudio.colorwheel.WheelPoint ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteManager ;
import com.sandy.scratchpad.colorstudio.core.gamut.Gamut ;
import com.sandy.scratchpad.colorstudio.core.palette.ColorRef ;
import com.sandy.scratchpad.colorstudio.core.palette.CustomPalette ;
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
 *   <li><b>Document state</b> (the custom palette; mixes from M4) changes
 *       only through commands on {@link #getCommands()}, so it can be undone.
 *       It is "dirty" while it differs from what was last opened or saved,
 *       so undoing back to the saved state clears the unsaved marker.</li>
 *   <li><b>View state</b> (selection, filter, view settings) is set
 *       directly; it is not undoable.</li>
 * </ul>
 *
 * Colours are identified by id. A supply paint's id is its name.
 *
 * Grows milestone by milestone: mixes and mixing state (M4),
 * target (M5), sessions (M6), image state (M7+).
 *
 * Not thread-safe: use it on the Swing event thread only.
 */
public class StudioModel {

    private final List<ModelListener> listeners = new CopyOnWriteArrayList<>() ;
    private final CommandStack        commands  = new CommandStack( this::fire ) ;

    private PaletteManager supply   = new PaletteManager( List.of() ) ;
    private String         selected = null ;
    private WheelFilter    filter   = WheelFilter.NONE ;
    private Set<String>    matching = Set.of() ;
    private ViewSettings   view     = ViewSettings.DEFAULT ;

    private CustomPalette  palette      = CustomPalette.EMPTY ;
    private CustomPalette  savedPalette = CustomPalette.EMPTY ;
    private String         paletteName  = UNTITLED ;
    private File           paletteFile  = null ;
    private Gamut          gamut        = Gamut.EMPTY ;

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
        return commands ;
    }

    // ---------------- Supply ----------------

    /** The user's paints, from palette.json. Read-only. */
    public PaletteManager getSupply() {
        return supply ;
    }

    public void setSupply( PaletteManager supply ) {
        this.supply = supply ;
        fire( new ModelEvent.SupplyLoaded( supply.getAll().size() ) ) ;
        if( selected != null && findPaint( selected ).isEmpty() ) setSelection( null ) ;
        refreshMatching() ;
        gamut = computeGamut( palette ) ;
        fire( new ModelEvent.PaletteChanged( palette ) ) ;
    }

    /** The supply paint with this id (its name). */
    public Optional<PaletteColor> findPaint( String id ) {
        if( id == null ) return Optional.empty() ;
        for( PaletteColor c : supply.getAll() ) {
            if( c.getName().equals( id ) ) return Optional.of( c ) ;
        }
        return Optional.empty() ;
    }

    // ---------------- Selection ----------------

    /** Id of the selected colour, or null. */
    public String getSelection() {
        return selected ;
    }

    public Optional<PaletteColor> getSelectedPaint() {
        return findPaint( selected ) ;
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
    public String        getPaletteName() { return paletteName ; }

    /** The file the palette was opened from or last saved to; null if never saved. */
    public File getPaletteFile() {
        return paletteFile ;
    }

    /** True if the palette differs from what was last opened or saved. */
    public boolean isPaletteDirty() {
        return !palette.equals( savedPalette ) ;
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

    /** Undoable: moves a member within the insertion order. */
    public void movePaletteMember( int from, int to ) {
        if( from < 0 || from >= palette.size() ) return ;
        editPalette( "Move " + displayName( palette.members().get( from ) ), p -> p.withMoved( from, to ) ) ;
    }

    /** Name to show for a colour. */
    public String displayName( ColorRef ref ) {
        return ref.id() ;   // Paint ids are names; mixes get names in M4
    }

    /**
     * Replaces the palette wholesale and fires the events. For commands
     * only: use the undoable methods above to edit the palette.
     */
    public void applyPalette( CustomPalette p ) {
        boolean wasDirty = isPaletteDirty() ;
        palette = p ;
        gamut   = computeGamut( p ) ;
        fire( new ModelEvent.PaletteChanged( p ) ) ;
        if( wasDirty != isPaletteDirty() ) fireDocument() ;
    }

    /**
     * Starts working on a palette just created or read from a file. It
     * counts as saved, and the undo history is cleared.
     *
     * @param file null for a new, never-saved palette
     */
    public void loadPalette( CustomPalette p, String name, File file ) {
        savedPalette = p ;
        paletteName  = ( name == null || name.isBlank() ) ? UNTITLED : name ;
        paletteFile  = file ;
        applyPalette( p ) ;
        commands.clear() ;
        fireDocument() ;
    }

    /** Records that the current palette was written to this file under this name. */
    public void paletteSaved( String name, File file ) {
        savedPalette = palette ;
        paletteName  = name ;
        paletteFile  = file ;
        fireDocument() ;
    }

    private void editPalette( String commandName, UnaryOperator<CustomPalette> edit ) {
        CustomPalette after = edit.apply( palette ) ;
        if( !after.equals( palette ) ) {
            commands.execute( new PaletteEditCommand( this, commandName, palette, after ) ) ;
        }
    }

    private void fireDocument() {
        fire( new ModelEvent.PaletteDocumentChanged( paletteName, paletteFile, isPaletteDirty() ) ) ;
    }

    private Gamut computeGamut( CustomPalette p ) {
        return Gamut.of( wheelPoints( p ) ) ;
    }

    private List<WheelPoint> wheelPoints( CustomPalette p ) {
        List<WheelPoint> pts = new ArrayList<>() ;
        for( ColorRef ref : p.members() ) {
            if( ref instanceof ColorRef.PaintRef paint ) {
                findPaint( paint.name() ).ifPresent( c -> pts.add( c.toWheelPoint() ) ) ;
            }
        }
        return pts ;
    }

    // ---------------- View settings ----------------

    public ViewSettings getView() {
        return view ;
    }

    public void setView( ViewSettings v ) {
        if( v.equals( view ) ) return ;
        view = v ;
        fire( new ModelEvent.ViewChanged( v ) ) ;
    }
}

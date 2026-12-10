package com.sandy.scratchpad.colorstudio.model.event;

import com.sandy.scratchpad.colorstudio.colorwheel.WheelPoint ;
import com.sandy.scratchpad.colorstudio.core.mixing.ResolvedColor ;
import com.sandy.scratchpad.colorstudio.core.palette.CustomPalette ;
import com.sandy.scratchpad.colorstudio.model.MixingState ;
import com.sandy.scratchpad.colorstudio.model.ViewSettings ;
import com.sandy.scratchpad.colorstudio.model.WheelFilter ;

import java.io.File ;

/**
 * A change to the studio model. Listeners check the concrete type with
 * instanceof. New event types are added here as the model grows.
 */
public sealed interface ModelEvent {

    /** The supply paints were (re)loaded. */
    record SupplyLoaded( int paintCount ) implements ModelEvent {}

    /**
     * The undo history changed.
     *
     * @param undoName menu text for Undo, e.g. "Undo Add Burnt Sienna", or "" if nothing to undo
     * @param redoName menu text for Redo, e.g. "Redo Add Burnt Sienna", or "" if nothing to redo
     */
    record UndoStateChanged( boolean canUndo, boolean canRedo,
                             String undoName, String redoName ) implements ModelEvent {}

    /** The selected colour changed. colorId is null when nothing is selected. */
    record SelectionChanged( String colorId ) implements ModelEvent {}

    /** The wheel filter changed; the set of matching colours may have changed with it. */
    record FilterChanged( WheelFilter filter, int matchCount ) implements ModelEvent {}

    /** View settings (fill, labels, gamut, palette sort) changed. */
    record ViewChanged( ViewSettings view ) implements ModelEvent {}

    /** The custom palette's members changed (edit, undo, redo, new or opened palette). */
    record PaletteChanged( CustomPalette palette ) implements ModelEvent {}

    /**
     * The palette's name, file or saved state changed.
     *
     * @param name  the palette name (from its file name; "Untitled" if never saved)
     * @param file  the file the palette was last opened from or saved to, or null if never saved
     * @param dirty true if the palette differs from what is in that file
     */
    record PaletteDocumentChanged( String name, File file, boolean dirty ) implements ModelEvent {}

    /**
     * The mixing pane changed (ingredients, parts, name or model), or the
     * live mix's colour did (a palette or supply change).
     *
     * @param live the live mix's colour, or null with no (resolvable) ingredients
     */
    record MixingChanged( MixingState state, ResolvedColor live ) implements ModelEvent {}

    /** Someone asked to point out a position on the wheel (e.g. "Locate on wheel"). */
    record LocateRequested( WheelPoint point ) implements ModelEvent {}
}

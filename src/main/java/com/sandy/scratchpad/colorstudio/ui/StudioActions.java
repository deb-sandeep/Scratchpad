package com.sandy.scratchpad.colorstudio.ui;

import com.sandy.scratchpad.colorstudio.ui.common.Icons ;
import com.sandy.scratchpad.colorstudio.ui.common.Icons.Glyph ;
import com.sandy.scratchpad.colorstudio.core.palette.ColorRef ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.ui.mixing.MixSearchRunner ;
import com.sandy.scratchpad.colorstudio.model.event.ModelEvent ;
import com.sandy.scratchpad.colorstudio.ui.theme.ThemeManager ;
import com.sandy.scratchpad.colorstudio.ui.theme.ThemeManager.Theme ;

import javax.swing.AbstractAction ;
import javax.swing.Action ;
import javax.swing.KeyStroke ;
import java.awt.Toolkit ;
import java.awt.event.ActionEvent ;
import java.awt.event.InputEvent ;
import java.awt.event.KeyEvent ;
import java.util.EnumMap ;
import java.util.Map ;

/**
 * Every user command as one shared Action, so the menu item and the
 * toolbar button for a command are always in step (enabled, name,
 * selected). Menus and toolbars look actions up here by {@link Id}.
 *
 * Commands that a later milestone implements are created disabled, with
 * a tooltip saying which milestone.
 */
public final class StudioActions {

    public enum Id {
        NEW_PALETTE, OPEN_PALETTE, SAVE_PALETTE, SAVE_PALETTE_AS,
        OPEN_SESSION, SAVE_SESSION, SAVE_SESSION_AS,
        ADD_TO_PALETTE, REMOVE_FROM_PALETTE,
        ADD_TO_MIX, ADD_MIX_TO_PALETTE, UPDATE_MIX, LOAD_MIX, CLEAR_MIX,
        FIND_MIX, CLEAR_TARGET,
        UNDO, REDO,
        THEME_LIGHT, THEME_DARK,
        EXIT, ABOUT
    }

    /** Callbacks the actions need from the main window. */
    public interface Host {
        void newPalette() ;
        void openPalette() ;
        void savePalette() ;
        void savePaletteAs() ;
        void openSession() ;
        void saveSession() ;
        void saveSessionAs() ;
        void requestExit() ;
        void showAbout() ;
    }

    private static final int MENU = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() ;
    private static final int SHIFT = InputEvent.SHIFT_DOWN_MASK ;

    private final Map<Id, Action> actions = new EnumMap<>( Id.class ) ;

    public StudioActions( StudioModel model, ThemeManager themes, Host host, MixSearchRunner search ) {

        define( Id.NEW_PALETTE,     "New palette",       key( KeyEvent.VK_N, MENU ), host::newPalette ) ;
        define( Id.OPEN_PALETTE,    "Open palette…",     key( KeyEvent.VK_O, MENU ), host::openPalette ) ;
        define( Id.SAVE_PALETTE,    "Save palette",      key( KeyEvent.VK_S, MENU ), host::savePalette ) ;
        define( Id.SAVE_PALETTE_AS, "Save palette as…",  null,                       host::savePaletteAs ) ;
        define( Id.OPEN_SESSION,    "Open session…",     key( KeyEvent.VK_O, MENU | SHIFT ), host::openSession ) ;
        define( Id.SAVE_SESSION,    "Save session",      key( KeyEvent.VK_S, MENU | SHIFT ), host::saveSession ) ;
        define( Id.SAVE_SESSION_AS, "Save session as…",  null,                               host::saveSessionAs ) ;

        Action add    = define( Id.ADD_TO_PALETTE,      "Add selected to palette",      key( KeyEvent.VK_A, MENU | SHIFT ),
                                () -> addSelected( model ) ) ;
        Action remove = define( Id.REMOVE_FROM_PALETTE, "Remove selected from palette", null,
                                () -> removeSelected( model ) ) ;
        Action toMix   = define( Id.ADD_TO_MIX,         "Add selected to mix",           key( KeyEvent.VK_M, MENU | SHIFT ),
                                 () -> { String id = model.getSelection() ; if( id != null ) model.addToMix( ColorRef.of( id ) ) ; } ) ;
        Action saveMix = define( Id.ADD_MIX_TO_PALETTE, "Add live mix to palette",       null, model::addLiveMixToPalette ) ;
        Action update  = define( Id.UPDATE_MIX,         "Update the mix being edited",   null, model::updateEditedMix ) ;
        Action loadMix = define( Id.LOAD_MIX,           "Edit selected mix in the mixing pane", null,
                                 () -> model.loadMixIntoPane( model.getSelection() ) ) ;
        Action clear   = define( Id.CLEAR_MIX,          "Clear mixing pane",             null,
                                 model::clearMixing ) ;
        Runnable follow = () -> {
            followSelection( add, remove, model ) ;
            String sel = model.getSelection() ;
            toMix  .setEnabled( model.canAddToMix( sel ) ) ;
            boolean editing = model.getEditedMix().isPresent() ;
            saveMix.setEnabled( model.getLiveMix().isPresent() && model.liveMixInPalette().isEmpty() ) ;
            saveMix.putValue( Action.NAME, editing ? "Save live mix as a new mix" : "Add live mix to palette" ) ;
            update .setEnabled( model.editedMixChanged() && model.whyCannotUpdate() == null ) ;
            loadMix.setEnabled( model.getPalette().mix( sel == null ? "" : sel ).isPresent() ) ;
            clear  .setEnabled( !model.getMixing().isEmpty() ) ;
        } ;
        follow.run() ;
        model.addListener( e -> {
            if( e instanceof ModelEvent.SelectionChanged || e instanceof ModelEvent.PaletteChanged
                || e instanceof ModelEvent.MixingChanged ) {
                follow.run() ;
            }
        } ) ;

        Action find  = define( Id.FIND_MIX,     "Find optimal mix",     key( KeyEvent.VK_F, MENU | SHIFT ), search::start ) ;
        Action clearT = define( Id.CLEAR_TARGET, "Clear target",        null, () -> model.setTarget( null ) ) ;
        find.putValue( Action.SHORT_DESCRIPTION, "Fill the mixing pane with the closest recipe to the target" ) ;
        Runnable followTarget = () -> {
            boolean has = model.getTarget().isPresent() ;
            find  .setEnabled( has && !search.isRunning() ) ;
            clearT.setEnabled( has ) ;
        } ;
        followTarget.run() ;
        model.addListener( e -> { if( e instanceof ModelEvent.TargetChanged ) followTarget.run() ; } ) ;
        search.addListener( s -> followTarget.run() ) ;

        Action undo = define( Id.UNDO, "Undo", key( KeyEvent.VK_Z, MENU ),         () -> model.getCommands().undo() ) ;
        Action redo = define( Id.REDO, "Redo", key( KeyEvent.VK_Z, MENU | SHIFT ), () -> model.getCommands().redo() ) ;
        followUndoState( undo, redo, model.getCommands().currentState() ) ;
        model.addListener( e -> {
            if( e instanceof ModelEvent.UndoStateChanged s ) followUndoState( undo, redo, s ) ;
        } ) ;

        Action light = define( Id.THEME_LIGHT, "Light", null, () -> themes.setTheme( Theme.LIGHT ) ) ;
        Action dark  = define( Id.THEME_DARK,  "Dark",  null, () -> themes.setTheme( Theme.DARK  ) ) ;
        followTheme( light, dark, themes.getTheme() ) ;
        themes.addListener( t -> followTheme( light, dark, t ) ) ;

        define( Id.EXIT,  "Exit",                  key( KeyEvent.VK_Q, MENU ), host::requestExit ) ;
        define( Id.ABOUT, "About Color Studio",    null,                       host::showAbout ) ;

        Icons.withIcon( get( Id.NEW_PALETTE ),        Glyph.NEW_FILE ) ;
        Icons.withIcon( get( Id.OPEN_PALETTE ),       Glyph.OPEN_FOLDER ) ;
        Icons.withIcon( get( Id.SAVE_PALETTE ),       Glyph.SAVE ) ;
        Icons.withIcon( get( Id.OPEN_SESSION ),       Glyph.OPEN_SESSION ) ;
        Icons.withIcon( get( Id.SAVE_SESSION ),       Glyph.SAVE_SESSION ) ;
        Icons.withIcon( get( Id.UNDO ),               Glyph.UNDO ) ;
        Icons.withIcon( get( Id.REDO ),               Glyph.REDO ) ;
        Icons.withIcon( get( Id.FIND_MIX ),           Glyph.SEARCH ) ;
        Icons.withIcon( get( Id.THEME_LIGHT ),        Glyph.SUN ) ;
        Icons.withIcon( get( Id.THEME_DARK ),         Glyph.MOON ) ;
        Icons.withIcon( get( Id.ADD_TO_PALETTE ),     Glyph.ADD_TO_PALETTE ) ;
        Icons.withIcon( get( Id.ADD_TO_MIX ),         Glyph.ADD_TO_MIX ) ;
        Icons.withIcon( get( Id.ADD_MIX_TO_PALETTE ), Glyph.ADD_TO_PALETTE ) ;
        Icons.withIcon( get( Id.UPDATE_MIX ),         Glyph.CHECK ) ;
        Icons.withIcon( get( Id.CLEAR_MIX ),          Glyph.TRASH ) ;
        Icons.withIcon( get( Id.CLEAR_TARGET ),       Glyph.CLOSE ) ;
    }

    public Action get( Id id ) {
        return actions.get( id ) ;
    }

    // ---------------- Internals ----------------

    private Action define( Id id, String name, KeyStroke accel, Runnable body ) {
        Action a = new AbstractAction( name ) {
            @Override
            public void actionPerformed( ActionEvent e ) {
                body.run() ;
            }
        } ;
        if( accel != null ) a.putValue( Action.ACCELERATOR_KEY, accel ) ;
        actions.put( id, a ) ;
        return a ;
    }

    private void notYet( Id id, String name, KeyStroke accel, String milestone ) {
        Action a = define( id, name, accel, () -> {} ) ;
        a.putValue( Action.SHORT_DESCRIPTION, name + " (coming in " + milestone + ")" ) ;
        a.setEnabled( false ) ;
    }

    private static void addSelected( StudioModel model ) {
        String id = model.getSelection() ;
        if( id != null ) model.addToPalette( ColorRef.of( id ) ) ;
    }

    private static void removeSelected( StudioModel model ) {
        String id = model.getSelection() ;
        if( id != null ) model.removeFromPalette( ColorRef.of( id ) ) ;
    }

    /** Add is possible for a selected colour not yet in the palette; Remove for one that is. */
    private static void followSelection( Action add, Action remove, StudioModel model ) {
        String  id = model.getSelection() ;
        boolean in = model.isInPalette( id ) ;
        add   .setEnabled( id != null && !in ) ;
        remove.setEnabled( in ) ;
    }

    private static void followUndoState( Action undo, Action redo, ModelEvent.UndoStateChanged s ) {
        undo.setEnabled( s.canUndo() ) ;
        redo.setEnabled( s.canRedo() ) ;
        undo.putValue( Action.NAME, s.canUndo() ? s.undoName() : "Undo" ) ;
        redo.putValue( Action.NAME, s.canRedo() ? s.redoName() : "Redo" ) ;
        undo.putValue( Action.SHORT_DESCRIPTION, undo.getValue( Action.NAME ) ) ;
        redo.putValue( Action.SHORT_DESCRIPTION, redo.getValue( Action.NAME ) ) ;
    }

    private static void followTheme( Action light, Action dark, Theme t ) {
        light.putValue( Action.SELECTED_KEY, t == Theme.LIGHT ) ;
        dark .putValue( Action.SELECTED_KEY, t == Theme.DARK  ) ;
    }

    private static KeyStroke key( int keyCode, int modifiers ) {
        return KeyStroke.getKeyStroke( keyCode, modifiers ) ;
    }
}

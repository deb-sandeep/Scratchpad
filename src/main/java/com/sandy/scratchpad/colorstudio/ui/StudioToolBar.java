package com.sandy.scratchpad.colorstudio.ui;

import com.sandy.scratchpad.colorstudio.ui.common.Icons ;
import com.sandy.scratchpad.colorstudio.ui.common.Icons.Glyph ;
import com.sandy.scratchpad.colorstudio.ui.StudioActions.Id ;

import javax.swing.Box ;
import javax.swing.ButtonGroup ;
import javax.swing.JButton ;
import javax.swing.JLabel ;
import javax.swing.JToggleButton ;
import javax.swing.JToolBar ;

/**
 * Icon buttons: New / Open / Save palette · Open / Save session · Undo, Redo ·
 * Find mix; on the right the Light | Dark theme switch and the session name.
 * Each button's label is its tooltip.
 */
public class StudioToolBar extends JToolBar {

    private final JLabel sessionLabel = new JLabel() ;

    public StudioToolBar( StudioActions actions ) {
        setFloatable( false ) ;
        setRollover( true ) ;

        add( button( actions, Id.NEW_PALETTE,  Glyph.NEW_FILE ) ) ;
        add( button( actions, Id.OPEN_PALETTE, Glyph.OPEN_FOLDER ) ) ;
        add( button( actions, Id.SAVE_PALETTE, Glyph.SAVE ) ) ;
        addSeparator() ;
        add( button( actions, Id.OPEN_SESSION, Glyph.OPEN_SESSION ) ) ;
        add( button( actions, Id.SAVE_SESSION, Glyph.SAVE_SESSION ) ) ;
        addSeparator() ;
        add( button( actions, Id.UNDO, Glyph.UNDO ) ) ;   // tooltip follows the action: "Undo Add Burnt Sienna"
        add( button( actions, Id.REDO, Glyph.REDO ) ) ;
        addSeparator() ;
        add( button( actions, Id.FIND_MIX, Glyph.SEARCH ) ) ;

        add( Box.createHorizontalGlue() ) ;

        ButtonGroup themeGroup = new ButtonGroup() ;
        for( Id id : new Id[]{ Id.THEME_LIGHT, Id.THEME_DARK } ) {
            JToggleButton b = Icons.iconOnly( new JToggleButton( actions.get( id ) ),
                                              id == Id.THEME_LIGHT ? Glyph.SUN : Glyph.MOON ) ;
            b.setToolTipText( id == Id.THEME_LIGHT ? "Light theme" : "Dark theme" ) ;
            themeGroup.add( b ) ;
            add( b ) ;
        }
        addSeparator() ;
        add( sessionLabel ) ;
        add( Box.createHorizontalStrut( 6 ) ) ;
        setSessionName( "untitled", false ) ;
    }

    /** Shows the session file name and the "unsaved" marker. */
    public void setSessionName( String name, boolean unsaved ) {
        sessionLabel.setText( "Session: " + name + ( unsaved ? " · unsaved" : "" ) ) ;
    }

    /** An icon button for the action; its name (e.g. "Undo Add Burnt Sienna") shows as the tooltip. */
    private static JButton button( StudioActions actions, Id id, Glyph g ) {
        return Icons.iconOnly( new JButton( actions.get( id ) ), g ) ;
    }
}

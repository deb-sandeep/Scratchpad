package com.sandy.scratchpad.colorstudio.ui;

import com.sandy.scratchpad.colorstudio.ui.StudioActions.Id ;

import javax.swing.Box ;
import javax.swing.ButtonGroup ;
import javax.swing.JButton ;
import javax.swing.JLabel ;
import javax.swing.JToggleButton ;
import javax.swing.JToolBar ;

/**
 * New / Open / Save palette · Open / Save session · Undo, Redo, then on the
 * right the Light | Dark theme switch and the session name.
 */
public class StudioToolBar extends JToolBar {

    private final JLabel sessionLabel = new JLabel() ;

    public StudioToolBar( StudioActions actions ) {
        setFloatable( false ) ;
        setRollover( true ) ;

        add( actions.get( Id.NEW_PALETTE ) ) ;
        add( actions.get( Id.OPEN_PALETTE ) ) ;
        add( actions.get( Id.SAVE_PALETTE ) ) ;
        addSeparator() ;
        add( actions.get( Id.OPEN_SESSION ) ) ;
        add( actions.get( Id.SAVE_SESSION ) ) ;
        addSeparator() ;
        add( fixedText( actions.get( Id.UNDO ), "Undo" ) ) ;
        add( fixedText( actions.get( Id.REDO ), "Redo" ) ) ;
        addSeparator() ;
        add( fixedText( actions.get( Id.FIND_MIX ), "Find mix" ) ) ;

        add( Box.createHorizontalGlue() ) ;

        ButtonGroup themeGroup = new ButtonGroup() ;
        for( Id id : new Id[]{ Id.THEME_LIGHT, Id.THEME_DARK } ) {
            JToggleButton b = new JToggleButton( actions.get( id ) ) ;
            b.setFocusable( false ) ;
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

    /**
     * A button whose text stays short even when the action's name grows
     * (e.g. "Undo Add Burnt Sienna"); the full name shows as its tooltip.
     */
    private static JButton fixedText( javax.swing.Action action, String text ) {
        JButton b = new JButton( action ) ;
        b.setHideActionText( true ) ;
        b.setText( text ) ;
        return b ;
    }
}

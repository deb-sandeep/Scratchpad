package com.sandy.scratchpad.colorstudio.ui;

import com.sandy.scratchpad.colorstudio.ui.SessionDocument.AutosaveResult ;

import javax.swing.ButtonGroup ;
import javax.swing.JMenu ;
import javax.swing.JOptionPane ;
import javax.swing.JRadioButtonMenuItem ;
import javax.swing.Timer ;
import java.awt.Component ;
import java.awt.Dialog ;
import java.awt.Toolkit ;
import java.awt.Window ;
import java.time.LocalTime ;
import java.time.format.DateTimeFormatter ;
import java.util.List ;
import java.util.concurrent.CopyOnWriteArrayList ;
import java.util.function.Consumer ;
import java.util.prefs.Preferences ;

/**
 * Saves the open session every so many seconds, if it has a file and
 * unsaved changes (see {@link SessionDocument#autosave()}). The interval
 * is an app preference, not part of the session; 0 means off. Results go
 * to the status bar, never to a dialog, and nothing is saved while a
 * dialog is open (the user may be in the middle of Save as or Open).
 */
public final class Autosave {

    /** The intervals the menu offers, in seconds. */
    public static final int[] PRESETS     = { 30, 60, 120, 300 } ;
    public static final int   MIN_SECONDS = 5 ;

    private static final String PREF_SECONDS = "autosaveSeconds" ;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern( "HH:mm:ss" ) ;

    private final SessionDocument          doc ;
    private final Preferences              prefs ;
    private final Timer                    timer ;
    private final List<Consumer<String>>   statusListeners  = new CopyOnWriteArrayList<>() ;
    private final List<Runnable>           settingListeners = new CopyOnWriteArrayList<>() ;
    private int seconds ;

    public Autosave( SessionDocument doc ) {
        this( doc, Preferences.userNodeForPackage( Autosave.class ) ) ;
    }

    Autosave( SessionDocument doc, Preferences prefs ) {
        this.doc   = doc ;
        this.prefs = prefs ;
        this.timer = new Timer( 1000, e -> tick() ) ;
        this.seconds = clamp( prefs.getInt( PREF_SECONDS, 0 ) ) ;
        restartTimer() ;
    }

    /** Seconds between autosaves; 0 when off. */
    public int getSeconds() {
        return seconds ;
    }

    /** Sets the interval (0 or less turns it off; anything else is at least {@value #MIN_SECONDS} s) and remembers it. */
    public void setSeconds( int s ) {
        s = clamp( s ) ;
        if( s == seconds ) return ;
        seconds = s ;
        prefs.putInt( PREF_SECONDS, s ) ;
        restartTimer() ;
        settingListeners.forEach( Runnable::run ) ;
        status( s == 0 ? "Autosave off" : "Autosave every " + describe( s ) ) ;
    }

    /** Messages for the status bar: saved, paused, failed, setting changed. */
    public void addStatusListener( Consumer<String> l ) {
        statusListeners.add( l ) ;
    }

    /** Saves now if there is something to save. What the timer does; public for tests and tools. */
    public AutosaveResult tick() {
        if( modalDialogOpen() ) return new AutosaveResult( AutosaveResult.Outcome.NOTHING_TO_SAVE, null ) ;
        AutosaveResult r = doc.autosave() ;
        if( r.outcome() == AutosaveResult.Outcome.SAVED ) status( r.message() + " at " + LocalTime.now().format( TIME ) ) ;
        else if( r.message() != null )                    status( r.message() ) ;
        return r ;
    }

    /** "30 s", "1 min", "2 min 30 s". */
    public static String describe( int s ) {
        if( s < 60 ) return s + " s" ;
        int m = s / 60, rest = s % 60 ;
        return m + " min" + ( rest == 0 ? "" : " " + rest + " s" ) ;
    }

    /** File → Autosave session: Off, the presets, and Custom… for any number of seconds. */
    public JMenu buildMenu( Component parent ) {
        JMenu menu = new JMenu( "Autosave session" ) ;
        menu.setToolTipText( "Save the open session (and its palette) on a timer, if it has a file and unsaved changes" ) ;
        ButtonGroup group = new ButtonGroup() ;

        JRadioButtonMenuItem off = new JRadioButtonMenuItem( "Off" ) ;
        off.addActionListener( e -> setSeconds( 0 ) ) ;
        group.add( off ) ;
        menu.add( off ) ;

        JRadioButtonMenuItem[] presets = new JRadioButtonMenuItem[ PRESETS.length ] ;
        for( int i = 0; i < PRESETS.length; i++ ) {
            int s = PRESETS[i] ;
            presets[i] = new JRadioButtonMenuItem( "Every " + describe( s ) ) ;
            presets[i].addActionListener( e -> setSeconds( s ) ) ;
            group.add( presets[i] ) ;
            menu.add( presets[i] ) ;
        }

        JRadioButtonMenuItem custom = new JRadioButtonMenuItem( "Custom…" ) ;
        custom.addActionListener( e -> {
            askCustom( parent ) ;
            follow( off, presets, custom ) ;   // cancelled: put the tick back where it was
        } ) ;
        group.add( custom ) ;
        menu.addSeparator() ;
        menu.add( custom ) ;

        follow( off, presets, custom ) ;
        settingListeners.add( () -> follow( off, presets, custom ) ) ;
        return menu ;
    }

    // ---------------- Internals ----------------

    private void follow( JRadioButtonMenuItem off, JRadioButtonMenuItem[] presets, JRadioButtonMenuItem custom ) {
        boolean preset = false ;
        off.setSelected( seconds == 0 ) ;
        for( int i = 0; i < PRESETS.length; i++ ) {
            boolean on = seconds == PRESETS[i] ;
            presets[i].setSelected( on ) ;
            preset |= on ;
        }
        boolean isCustom = seconds != 0 && !preset ;
        custom.setSelected( isCustom ) ;
        custom.setText( isCustom ? "Custom: every " + describe( seconds ) + "…" : "Custom…" ) ;
    }

    private void askCustom( Component parent ) {
        Object answer = JOptionPane.showInputDialog( parent,
                "Save the session every how many seconds? (at least " + MIN_SECONDS + "; 0 turns autosave off)",
                "Autosave session", JOptionPane.QUESTION_MESSAGE, null, null, seconds == 0 ? 60 : seconds ) ;
        if( answer == null ) return ;
        try {
            setSeconds( Integer.parseInt( answer.toString().trim() ) ) ;
        }
        catch( NumberFormatException e ) {
            Toolkit.getDefaultToolkit().beep() ;
            status( "Autosave unchanged: \"" + answer + "\" is not a whole number of seconds" ) ;
        }
    }

    private void restartTimer() {
        timer.stop() ;
        if( seconds == 0 ) return ;
        timer.setInitialDelay( seconds * 1000 ) ;
        timer.setDelay( seconds * 1000 ) ;
        timer.start() ;
    }

    private static int clamp( int s ) {
        return s <= 0 ? 0 : Math.max( MIN_SECONDS, s ) ;
    }

    private static boolean modalDialogOpen() {
        for( Window any : Window.getWindows() ) {
            if( any instanceof Dialog d && d.isModal() && d.isVisible() ) return true ;
        }
        return false ;
    }

    private void status( String message ) {
        statusListeners.forEach( l -> l.accept( message ) ) ;
    }
}

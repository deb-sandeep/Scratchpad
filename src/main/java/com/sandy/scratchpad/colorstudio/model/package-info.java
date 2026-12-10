/**
 * Application state. {@link com.sandy.scratchpad.colorstudio.model.StudioModel}
 * holds everything the UI shows and fires typed events when it changes.
 * Panels never talk to each other: they listen to the model and change it
 * only through commands. Mutate the model on the Swing event thread only.
 */
package com.sandy.scratchpad.colorstudio.model;

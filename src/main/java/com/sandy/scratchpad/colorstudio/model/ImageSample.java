package com.sandy.scratchpad.colorstudio.model;

import com.sandy.scratchpad.colorstudio.colorwheel.RgbColor ;

/** A colour read off the image: where (image coordinates) and what (5×5 average). */
public record ImageSample( int x, int y, RgbColor rgb ) {}

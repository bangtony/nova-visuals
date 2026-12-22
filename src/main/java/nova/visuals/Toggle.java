package nova.visuals;

import java.awt.*;
import java.awt.geom.*;
import static java.lang.Math.*;

/** BANGTool spring and pulse with Nova's original 75 x 42 switch styling. */
final class Toggle {

    private boolean on;
    private double position, velocity, color, pulse, hover;

    Toggle(boolean on) {
        this.on = on;
        settle();
    }

    void settle() {
        position = color = on ? 1 : 0;
        velocity = pulse = hover = 0;
    }

    void flip() {
        on = !on;
        pulse = on ? 1 : 0;
    }

    /** The same picture for another thread, while this switch goes on moving. */
    Toggle still() {
        var copy=new Toggle(on);
        copy.position=position;
        copy.velocity=velocity;
        copy.color=color;
        copy.pulse=pulse;
        copy.hover=hover;
        return copy;
    }

    boolean isOn() { return on; }
    double position() { return position; }
    double color() { return color; }
    double pulse() { return pulse; }

    boolean advance(double seconds, boolean hovered) {
        double target = on ? 1 : 0, hoverTarget = hovered ? 1 : 0;
        if (position==target && velocity==0 && color==target && pulse==0 && hover==hoverTarget)
            return false;
        double dt = clamp(seconds,0.001,0.05);
        // Semi-implicit Euler. Reversing a click preserves the current velocity.
        velocity += ((target-position)*175.0 - velocity*13.5)*dt;
        position += velocity*dt;
        if (abs(target-position)<0.0015 && abs(velocity)<0.015) {
            position = target;
            velocity = 0;
        }
        color += (target-color)*(1-exp(-dt*14));
        if (abs(target-color)<0.002) color = target;
        pulse = max(0,pulse-dt*2.1);
        hover += (hoverTarget-hover)*(1-exp(-dt*16));
        if (abs(hoverTarget-hover)<0.0001) hover = hoverTarget;
        return true;
    }

    private static Color accent(int rgb,double alpha) {
        return new Color(rgb | ((int)round(255*alpha)<<24),true);
    }

    private static void capsule(Graphics2D g, Color c, double x, double y,
                                double width, double height, double radius) {
        g.setColor(c);
        g.fill(new RoundRectangle2D.Double(x,y,width,height,2*radius,2*radius));
    }

    private Color blend(int off,int on) {
        int r = (int)round((off>>16)*(1-color) + (on>>16)*color);
        int g = (int)round(((off>>8)&255)*(1-color) + ((on>>8)&255)*color);
        int b = (int)round((off&255)*(1-color) + (on&255)*color);
        return new Color(r,g,b);
    }

    void draw(Graphics2D parent, double x, double y, double scale, Appearance style) {
        Graphics2D g = (Graphics2D)parent.create();
        try {
            g.translate(x,y);
            g.scale(scale,scale);
            g.translate(-37.5,-21);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            // Scale BANGTool's motion distances to Nova's knob travel (32 vs 16).
            if (pulse>0.02) {
                double pad = 3+pulse*4;
                capsule(g,accent(style.accent(),pulse*0.20),-pad,-pad,75+2*pad,42+2*pad,21+pad);
            }
            capsule(g,blend(style.light()?0xb3bbcb:0x323232,style.accent()),0,0,75,42,21);
            double radius = 16+hover*0.6;
            double travel = clamp(position,0.0,1.0);
            double stretch = min(1,abs(velocity)*0.24+4*travel*(1-travel)*0.90)*19;
            double cx = 21+clamp(position,-0.08,1.08)*32;
            double left = max(4,cx-radius-stretch*0.5);
            double right = min(71,cx+radius+stretch*0.5);
            if (pulse>0.02) {
                double r = radius+(1-pulse)*16;
                g.setColor(accent(style.accent(),pulse*pulse*0.70));
                g.setStroke(new BasicStroke(3.2f));
                g.draw(new Ellipse2D.Double(cx-r,21-r,2*r,2*r));
            }
            capsule(g,blend(style.light()?0xffffff:0xa2a2a2,0x141414),left,21-radius,right-left,2*radius,radius);
        } finally {
            g.dispose();
        }
    }
}


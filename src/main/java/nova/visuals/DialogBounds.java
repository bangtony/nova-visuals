package nova.visuals;

/** Screen edges expressed in the centered menu's coordinate system. */
record DialogBounds(double left, double top) {
    static final DialogBounds DEFAULT=new DialogBounds(8,8);

    static DialogBounds forMenu(double x,double y,double scale) {
        return new DialogBounds(8-x/scale,8-y/scale);
    }

    double x(double value,int width) {
        return Math.clamp(value,left,Menu.WIDTH-left-width);
    }
    double y(double value,int height) {
        return Math.clamp(value,top,Menu.HEIGHT-top-height);
    }
}

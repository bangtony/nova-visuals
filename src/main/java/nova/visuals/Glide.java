package nova.visuals;

/** Follows a value without a jump, also when the aim changes on the way. */
final class Glide {
    double at,speed;

    void set(double value) {
        at=value;
        speed=0;
    }
    /** The larger "quick", the sooner it is there: about 5/quick seconds. */
    void go(double aim,double dt,double quick) {
        double far=at-aim,step=(speed+quick*far)*dt,fall=Math.exp(-quick*dt);
        speed=(speed-quick*step)*fall;
        at=aim+(far+step)*fall;
        if (Math.abs(at-aim)<5e-4 && Math.abs(speed)<5e-3) set(aim);
    }
}

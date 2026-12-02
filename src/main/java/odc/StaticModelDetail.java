package odc;

/** Exact whitelist of decorative baked cuboid faces. Coordinates are model pixels.
 * A resource-pack model with different geometry does not match. Ports, glass,
 * lamps, panels, silhouette and cable contact faces are deliberately excluded. */
final class StaticModelDetail {
    private static final String METAL="odc:blocks/transformer_case_metal";
    private StaticModelDetail(){}
    static boolean omit(String block,String texture,int part,int rotation,double[] min,double[] max){
        if(!METAL.equals(texture))return false;
        double[] a=min.clone(),b=max.clone();
        switch(rotation){
            case 90:a[0]=min[2];b[0]=max[2];a[2]=16-max[0];b[2]=16-min[0];break;
            case 180:a[0]=16-max[0];b[0]=16-min[0];a[2]=16-max[2];b[2]=16-min[2];break;
            case 270:a[0]=16-max[2];b[0]=16-min[2];a[2]=min[0];b[2]=max[0];break;
            case 0:break;
            default:return false;
        }
        if(block.startsWith("transformer_t")&&(part==0||part==1)){
            // Every second vertical cooling fin; retain backing grille and half the fins.
            for(int i=1;i<5;i+=2){double x=(part==0?2.6:6.6)+1.6*i;
                if(face(a,b,x,5.5,.35,x+.65,14.5,1.45))return true;}
            for(int i=1;i<(part==0?8:9);i+=2){double x=(part==0?3.6:0)+1.55*i;
                if(face(a,b,x,5.4,14.6,x+.65,14.6,15.65))return true;}
        }
        if(block.startsWith("liquid_chiller_t")){
            // Keep two of four decorative horizontal slats on each side.
            for(int y=6;y<=10;y+=4)
                if(face(a,b,.45,y,2.25,.89,y+.62,13.75)||face(a,b,15.11,y,2.25,15.55,y+.62,13.75))return true;
        }
        if(block.startsWith("network_terminal")){
            // Door handle only; no connector, keyboard, screen or indicator.
            if(part==0&&face(a,b,14.3,7,.3,15,10.6,.9))return true;
            if(part==1&&face(a,b,12.1,7,.3,12.8,10.6,.9))return true;
        }
        return false;
    }
    private static boolean eq(double a,double b){return Math.abs(a-b)<.002;}
    private static boolean face(double[] min,double[] max,double x,double y,double z,double X,double Y,double Z){
        double[] lo={x,y,z},hi={X,Y,Z};
        for(int axis=0;axis<3;axis++){
            if(!eq(min[axis],max[axis])||!eq(min[axis],lo[axis])&&!eq(min[axis],hi[axis]))continue;
            boolean ok=true;for(int k=0;k<3;k++)if(k!=axis)ok&=eq(min[k],lo[k])&&eq(max[k],hi[k]);
            if(ok)return true;
        }
        return false;
    }
}

package odc;

import java.util.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.renderer.vertex.VertexFormatElement;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.pipeline.UnpackedBakedQuad;

/** Bake the emission into the Forge lightmap of lamp and active screen faces only.
 * The static meshes remain in their normal chunk render batches.
 * The tiny indicators embedded in larger textures get their own precise quads.
 */
final class EmissiveModels {
    private static final String PREFIX=ODC.ID+":blocks/";
    private static final float LIGHT=IndicatorVisual.FULL_LIGHT/32767f;
    private EmissiveModels(){}
    static void bake(ModelBakeEvent e){
        for(ModelResourceLocation key:new ArrayList<>(e.getModelRegistry().getKeys())){
            if(!key.toString().startsWith(ODC.ID+":")||"inventory".equals(key.getVariant()))continue;
            String name=key.toString().substring(ODC.ID.length()+1).split("#",2)[0];
            if(!(name.startsWith("transformer_t")||name.startsWith("liquid_chiller_t")||
                name.startsWith("network_terminal")||name.equals("radio_station")||
                name.equals("satellite_station")||name.equals("telecom_tower")||
                name.equals("computer")||name.equals("laptop")||name.equals("power_relay")))continue;
            IBakedModel model=e.getModelRegistry().getObject(key);
            if(model==null)continue;
            EnumFacing front=null;int part=-1;
            for(String property:key.getVariant().split(",")){
                if(property.startsWith("facing="))front=EnumFacing.byName(property.substring(7));
                if(property.startsWith("part="))try{part=Integer.parseInt(property.substring(5));}catch(NumberFormatException ignored){}
            }
            LampModel wrapped=new LampModel(model,front,name,part);
            if(wrapped.changed)e.getModelRegistry().putObject(key,wrapped);
        }
    }
    /** Static ODC models have fixed quads for each already-resolved variant. */
    private static final class LampModel extends BakedModelWrapper<IBakedModel> {
        final List<BakedQuad>[] faces,baseFaces,reducedFaces,simpleFaces,simpleBaseFaces,simpleReducedFaces;
        boolean changed;
        @SuppressWarnings("unchecked")
        LampModel(IBakedModel original,EnumFacing front,String block,int part){
            super(original);
            faces=(List<BakedQuad>[])new List<?>[7];baseFaces=(List<BakedQuad>[])new List<?>[7];reducedFaces=(List<BakedQuad>[])new List<?>[7];simpleFaces=(List<BakedQuad>[])new List<?>[7];simpleBaseFaces=(List<BakedQuad>[])new List<?>[7];simpleReducedFaces=(List<BakedQuad>[])new List<?>[7];
            for(int i=0;i<7;i++){
                EnumFacing side=i==6?null:EnumFacing.VALUES[i];
                List<BakedQuad> source=original.getQuads(null,side,0);
                baseFaces[i]=Collections.unmodifiableList(new ArrayList<>(source));
                List<BakedQuad> out=new ArrayList<>(source.size()),reduced=new ArrayList<>(source.size());
                for(BakedQuad q:source){
                    String texture=q.getSprite().getIconName();
                    // Laptop art is shared with the item model; only the placed
                    // screen's viewing face uses the existing emissive pipeline.
                    String name=texture.equals(ODC.ID+":items/laptop_screen")?"laptop_screen":
                        texture.startsWith(PREFIX)?texture.substring(PREFIX.length()):null;
                    if(name==null){out.add(q);reduced.add(q);continue;}
                    if(IndicatorVisual.litFace(name,front!=null&&q.getFace()==front)){
                        BakedQuad glow=bright(q,null);
                        out.add(glow==null?q:glow);reduced.add(glow==null?q:glow);changed|=glow!=null;
                    }else{
                        out.add(q);reduced.add(q);
                        int[] pixels=IndicatorVisual.pixels(name);
                        for(int k=0;k<pixels.length;k+=2){
                            BakedQuad glow=bright(q,new int[]{pixels[k],pixels[k+1]});
                            if(glow!=null){out.add(glow);changed=true;}
                        }
                    }
                }
                faces[i]=Collections.unmodifiableList(out);reducedFaces[i]=Collections.unmodifiableList(reduced);
                simpleFaces[i]=simplify(out,block,part,front);simpleBaseFaces[i]=simplify(baseFaces[i],block,part,front);simpleReducedFaces[i]=simplify(reduced,block,part,front);
                changed|=simpleBaseFaces[i].size()!=baseFaces[i].size();
            }
        }
        private static List<BakedQuad> simplify(List<BakedQuad> source,String block,int part,EnumFacing front){
            if(front==null||!(block.startsWith("transformer_t")||block.startsWith("liquid_chiller_t")||block.startsWith("network_terminal")))return Collections.unmodifiableList(source);
            int rotation=front==EnumFacing.NORTH?0:front==EnumFacing.EAST?90:front==EnumFacing.SOUTH?180:front==EnumFacing.WEST?270:-1;
            List<BakedQuad> out=new ArrayList<>(source.size());
            for(BakedQuad q:source){
                if(!"odc:blocks/transformer_case_metal".equals(q.getSprite().getIconName())){out.add(q);continue;}
                int stride=q.getFormat().getIntegerSize();int[] data=q.getVertexData();
                if(stride<3||data.length!=4*stride){out.add(q);continue;}
                double[] min={Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY};
                double[] max={Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY};
                for(int v=0;v<4;v++)for(int k=0;k<3;k++){double n=16.0*Float.intBitsToFloat(data[v*stride+k]);min[k]=Math.min(min[k],n);max[k]=Math.max(max[k],n);}
                if(!StaticModelDetail.omit(block,q.getSprite().getIconName(),part,rotation,min,max))out.add(q);
            }
            return Collections.unmodifiableList(out);
        }
        @Override public List<BakedQuad> getQuads(IBlockState state,EnumFacing side,long rand){
            GraphicsOptions g=ClientGraphics.get();int i=side==null?6:side.ordinal();
            boolean full=g.on(GraphicsOptions.Option.STATIC_MODEL_DETAIL);
            return !g.on(GraphicsOptions.Option.GLOW)?(full?baseFaces[i]:simpleBaseFaces[i]):g.on(GraphicsOptions.Option.STATIC_GLOW_DETAIL)?(full?faces[i]:simpleFaces[i]):(full?reducedFaces[i]:simpleReducedFaces[i]);
        }
    }
    /** Preserve source winding/UV rotations. The 16x16 mask uses UV-space
     * interpolation, so the same indicator works in every block orientation. */
    private static BakedQuad bright(BakedQuad q,int[] pixel){
        VertexFormat source=q.getFormat();
        int stride=source.getIntegerSize(),uv=source.getUvOffsetById(0)/4;
        int[] data=q.getVertexData();
        if(stride<5||uv<3||uv+1>=stride||data.length<stride*4)return null;
        float[][] pos=new float[4][3],tex=new float[4][2];
        for(int i=0;i<4;i++){
            int k=i*stride;
            for(int a=0;a<3;a++)pos[i][a]=Float.intBitsToFloat(data[k+a]);
            tex[i][0]=Float.intBitsToFloat(data[k+uv]);tex[i][1]=Float.intBitsToFloat(data[k+uv+1]);
        }
        TextureAtlasSprite sprite=q.getSprite();
        if(pixel!=null){
            float minU=Float.POSITIVE_INFINITY,minV=Float.POSITIVE_INFINITY,maxU=Float.NEGATIVE_INFINITY,maxV=Float.NEGATIVE_INFINITY;
            for(float[] t:tex){minU=Math.min(minU,t[0]);maxU=Math.max(maxU,t[0]);minV=Math.min(minV,t[1]);maxV=Math.max(maxV,t[1]);}
            float l=Math.max(minU,sprite.getInterpolatedU(pixel[0])),r=Math.min(maxU,sprite.getInterpolatedU(pixel[0]+1));
            float b=Math.max(minV,sprite.getInterpolatedV(pixel[1])),t=Math.min(maxV,sprite.getInterpolatedV(pixel[1]+1));
            if(l>=r||b>=t)return null;
            float du1=tex[1][0]-tex[0][0],dv1=tex[1][1]-tex[0][1],du3=tex[3][0]-tex[0][0],dv3=tex[3][1]-tex[0][1];
            float det=du1*dv3-du3*dv1;
            if(Math.abs(det)<1e-12)return null;
            float[][] next=new float[4][3],coords=new float[4][2];
            EnumFacing face=q.getFace();
            for(int i=0;i<4;i++){
                float u=tex[i][0]<(minU+maxU)*.5f?l:r,v=tex[i][1]<(minV+maxV)*.5f?b:t;
                float du=u-tex[0][0],dv=v-tex[0][1],a=(du*dv3-dv*du3)/det,c=(du1*dv-dv1*du)/det;
                for(int k=0;k<3;k++)next[i][k]=pos[0][k]+a*(pos[1][k]-pos[0][k])+c*(pos[3][k]-pos[0][k]);
                // Offset only the luminous lens by a tiny amount to avoid z-fighting.
                float offset=.0015f;
                next[i][0]+=face==EnumFacing.EAST?offset:face==EnumFacing.WEST?-offset:0;
                next[i][1]+=face==EnumFacing.UP?offset:face==EnumFacing.DOWN?-offset:0;
                next[i][2]+=face==EnumFacing.SOUTH?offset:face==EnumFacing.NORTH?-offset:0;
                // Contract within the single texel: neighboring metal must not glow.
                float uc=(l+r)*.5f,vc=(b+t)*.5f;
                coords[i][0]=uc+(u-uc)*.90f;coords[i][1]=vc+(v-vc)*.90f;
            }
            pos=next;tex=coords;
        }
        VertexFormat format=DefaultVertexFormats.BLOCK;
        UnpackedBakedQuad.Builder builder=new UnpackedBakedQuad.Builder(format);
        builder.setTexture(sprite);builder.setQuadOrientation(q.getFace());builder.setApplyDiffuseLighting(false);builder.setQuadTint(-1);
        for(int i=0;i<4;i++)for(int k=0;k<format.getElementCount();k++){
            VertexFormatElement element=format.getElement(k);
            switch(element.getUsage()){
                case POSITION:builder.put(k,pos[i][0],pos[i][1],pos[i][2],1);break;
                case COLOR:builder.put(k,1,1,1,1);break;
                case UV:if(element.getIndex()==0)builder.put(k,tex[i][0],tex[i][1]);else if(element.getIndex()==1)builder.put(k,LIGHT,LIGHT);else builder.put(k);break;
                default:builder.put(k);break;
            }
        }
        return builder.build();
    }
}

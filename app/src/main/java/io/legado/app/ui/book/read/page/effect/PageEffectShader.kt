package io.legado.app.ui.book.read.page.effect

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import io.legado.app.help.config.ReadPageEffect
import kotlin.random.Random

/** Each program samples the two frozen frames in local pixel coordinates. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class PageEffectShader(effect: ReadPageEffect) {
    private val shader = RuntimeShader(COMMON + when (effect) {
        ReadPageEffect.CURL -> CURL
        ReadPageEffect.GLIDE -> GLIDE
        ReadPageEffect.FAN -> FAN
        ReadPageEffect.INK -> INK
        ReadPageEffect.FIREFLIES -> FIREFLIES
        ReadPageEffect.BLINDS -> BLINDS
        ReadPageEffect.WAVE -> WAVE
        ReadPageEffect.MOSAIC -> MOSAIC
        ReadPageEffect.SAKURA -> SAKURA_WASH
        ReadPageEffect.SNOW -> SNOW_WASH
        ReadPageEffect.STARS -> STAR_WASH
        ReadPageEffect.LINES -> error("Line bands are drawn on Canvas")
    })
    private val paint = Paint().also { it.shader = shader }

    init {
        if (effect == ReadPageEffect.INK || effect == ReadPageEffect.FIREFLIES ||
            effect == ReadPageEffect.MOSAIC || effect == ReadPageEffect.SAKURA ||
            effect == ReadPageEffect.SNOW || effect == ReadPageEffect.STARS
        ) {
            shader.setInputShader("field", texture(noise, Shader.TileMode.REPEAT))
        }
    }

    fun bind(first: Bitmap, second: Bitmap, color: Int, night: Boolean) {
        shader.setInputShader("front", texture(first))
        shader.setInputShader("next", texture(second))
        shader.setFloatUniform("size", first.width.toFloat(), first.height.toFloat())
        shader.setFloatUniform("night", if (night) 1f else 0f)
        shader.setFloatUniform("tone", Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)
    }

    private fun texture(bitmap: Bitmap, tile: Shader.TileMode = Shader.TileMode.CLAMP) =
        BitmapShader(bitmap, tile, tile).apply { setFilterMode(BitmapShader.FILTER_MODE_LINEAR) }

    fun draw(canvas: Canvas, w: Int, h: Int, progress: Float, grab: Float) {
        shader.setFloatUniform("p", progress)
        shader.setFloatUniform("grab", grab)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private companion object {
        // The grain stays fixed during a drag, including when the user reverses.
        val noise by lazy {
            val rng = Random(1462)
            Bitmap.createBitmap(
                IntArray(256 * 256) { Color.rgb(rng.nextInt(256), 0, 0) },
                256, 256, Bitmap.Config.ARGB_8888
            )
        }

        const val COMMON = """
            uniform shader front;
            uniform shader next;
            uniform float2 size;
            uniform float p;
            uniform float grab;
            uniform float night;
            uniform float3 tone;
            const float PI = 3.14159265;
            float bell(float t) { return exp(-t*t); }
            float sat(float t) { return clamp(t, 0.0, 1.0); }
            float3 shine(float3 c, float k) {
                return c + float3(1.0,0.971,0.909)*k*(1.0-0.64*night)*(1.0-0.68*c);
            }
            float inside(float2 v, float h) {
                return min(min(v.x,1.0-v.x),min(v.y,h-v.y));
            }
            float contact(float x,float width) {
                float q=max(x,0.0)/width;
                return 0.25*exp(-q*2.1)+0.12*exp(-q*0.62);
            }
        """

        // Inverse projection onto a cylinder whose axis follows the finger height.
        const val CURL = """
            half4 main(float2 xy) {
                float2 v=xy/size.x;
                float h=size.y/size.x, aa=0.78/size.x;
                float angle=(grab-0.5)*1.18*smoothstep(0.0,0.28,p)*(1.0-p);
                float2 n=normalize(float2(1.0,angle));
                float r=max(0.0001,0.098*pow(max(0.0,sin(PI*p)),0.77))*(0.96+0.17*abs(2.0*grab-1.0));
                float x=dot(v-float2(1.0-p,h*0.5),n);
                float q=x+r, bend=sat(q/r);
                float arc=asin(bend)*r;
                float2 a=v+n*(arc-max(0.0,q));
                float2 b=v+n*((PI*r-arc)-min(q,0.0)-q);
                float dist=inside(b,h);
                float cover=smoothstep(-aa,aa,max(inside(a,h),dist)+aa)*smoothstep(-aa,aa,-x);
                float shade=contact(x,0.031+0.55*r)*smoothstep(0.0,0.075,p)*smoothstep(0.0,0.065,1.0-p);
                float3 below=next.eval(xy).rgb*(1.0-shade);
                if (cover<0.001) return half4(below,1.0);
                float3 face=front.eval(a*size.x).rgb;
                face=shine(face*(1.0-0.17*bend*bend),0.038*bell((bend-0.38)*3.4)*smoothstep(0.0,0.21,bend));
                float outside=max(0.0,-dist)*0.76;
                float shadow=0.225*exp(-outside/(0.014+1.04*r))+0.125*exp(-outside/(0.07*r+0.003));
                face*=1.0-shadow*smoothstep(0.0,0.055,p);
                float3 back=mix(tone,front.eval(b*size.x).rgb,0.16-0.06*night);
                float along=x/r;
                float dim=0.18*bend*bend*bend+0.057*bell((along+1.75)*0.83);
                back=shine(back*(1.0-dim),0.033+0.144*bell((along+0.50)*2.2)+0.14*night);
                back*=1.0-0.075*exp(-max(0.0,dist)/0.018);
                back=shine(back,0.38*bell(dist*size.x/1.25));
                float3 leaf=mix(face,back,smoothstep(-aa,aa,dist));
                leaf=shine(leaf,0.11*bell(x*size.x/0.84));
                return half4(mix(below,leaf,cover),1.0);
            }
        """

        const val GLIDE = """
            half4 main(float2 xy) {
                float2 v=xy/size.x;
                float h=size.y/size.x, aa=1.0/size.x;
                float z=sin(PI*p), y=xy.y/size.y;
                float edge=1.0-p+z*(0.092-0.147*bell((y-grab)*3.45)+0.068*(y-0.5)*(grab-0.5));
                float x=v.x-edge;
                float3 below=next.eval(xy).rgb;
                below*=1.0-z*(0.047+0.245*exp(-max(x,0.0)/0.065)+0.118*exp(-max(x,0.0)/0.011));
                if (x>aa) return half4(below,1.0);
                float2 src=float2(1.0+x*(1.0+0.021*z),v.y+(y-grab)*0.055*z*exp(x/0.48));
                float cover=smoothstep(-aa,aa,inside(src,h))*smoothstep(-aa,aa,-x);
                src.x-=z*0.014*sin(x*7.2)*exp(x/0.27);
                float3 c=front.eval(src*size.x).rgb;
                c*=1.0-z*(0.09*bell((x+0.17)/0.089)+0.07*exp(x/0.008));
                c=shine(c,z*(0.114*bell((x+0.054)/0.061)+0.23*exp(x/0.003)));
                return half4(mix(below,c,cover),1.0);
            }
        """

        const val FAN = """
            half4 main(float2 xy) {
                float h=size.y/size.x, aa=1.0/size.x;
                float2 pivot=float2(0.14,h+0.52);
                float2 d=xy/size.x-pivot;
                float rad=length(d), a=atan(d.x/(-d.y));
                float z=sin(PI*p);
                float edge=atan((0.86-p)/(h*0.5+0.52))+0.55*pow(1.0-p,5.0)-0.19*pow(p,5.0);
                float span=0.465*z;
                float t=(a-edge)/max(0.0001,span)+1.0;
                float m=smoothstep(0.0,1.0,t);
                float rib=t*5.0, f=fract(rib);
                float crest=1.0-abs(f*2.0-1.0);
                float fold=sin(2.0*PI*rib);
                float depth=0.5-0.5*cos(2.0*PI*rib);
                float angle=a+span*0.33*sat(t)*sat(t)-0.004*fold*m*min(1.0,z*4.0);
                float2 src=pivot+(rad*(1.0-0.014*depth*m))*float2(sin(angle),-cos(angle));
                float edgeDist=min((edge-a)*rad,inside(src,h));
                float3 below=next.eval(xy).rgb*(1.0-contact(-edgeDist,0.056)*min(1.0,z*5.0));
                if (edgeDist < -aa) return half4(below,1.0);
                float3 leaf=front.eval(src*size.x).rgb;
                float k=(0.077*clamp(fold*2.6,-1.0,1.0)+0.115*(crest-0.55))*m;
                leaf*=1.0+min(0.0,k)*1.55-0.115*m*bell(min(f,1.0-f)*11.0);
                leaf=shine(leaf,(max(0.0,k)*1.18+0.093*bell((f-0.5)*13.0))*m+0.16*bell(edgeDist/0.002));
                return half4(mix(below,leaf,smoothstep(-aa,aa,edgeDist)),1.0);
            }
        """

        const val INK = """
            uniform shader field;
            float grain(float2 a) { return field.eval(a+0.5).r; }
            float smoothNoise(float2 a) {
                float2 f=fract(a);
                return grain(floor(a)+f*f*(3.0-2.0*f));
            }
            float wash(float2 a) {
                float2x2 m=float2x2(1.72,1.13,-1.13,1.72);
                float n=smoothNoise(a)*0.52;
                a=m*a+9.4; n+=smoothNoise(a)*0.259;
                a=m*a+4.1; n+=smoothNoise(a)*0.133;
                a=m*a+24.4; n+=smoothNoise(a)*0.068;
                return n+0.022*smoothNoise(m*a);
            }
            half4 main(float2 xy) {
                float2 v=xy/size.x;
                float a=v.x-(1.305-1.61*p);
                if (a < -0.43) return front.eval(xy);
                if (a > 0.43) return next.eval(xy);
                float2 flow=v*float2(0.68,0.90);
                float coarse=wash(flow*3.0+float2(6.0,16.0));
                float warp=wash(flow*10.6+coarse*3.3);
                float detail=wash(v*59.0+warp*2.9);
                float fiber=grain(v*1190.0);
                float envelope=smoothstep(0.0,0.13,p)*smoothstep(0.0,0.13,1.0-p);
                float tide=a+((coarse-0.49)*0.57+(warp-0.51)*0.17+(detail-0.49)*0.075+(fiber-0.5)*0.016)*(0.56+0.44*envelope);
                float edge=bell(tide/0.116)*envelope;
                float rim=bell((tide+0.012)/0.009)*envelope;
                float veil=smoothstep(-0.058,0.004,tide)*smoothstep(-0.112,0.004,-tide);
                float pigment=edge*(0.2+0.42*smoothstep(0.30,0.72,warp)+0.33*detail);
                float scatter=smoothstep(0.85,0.965,grain(v*157.0))*0.6*bell((tide+0.05)/0.17)*envelope;
                float weight=(pigment*0.51+rim*0.15+veil*0.34+scatter)*(0.89+fiber*0.21);
                float3 c1=mix(float3(0.19,0.32,0.29),float3(0.57,0.77,0.77),night);
                float3 c2=mix(float3(0.04,0.125,0.137),float3(0.35,0.55,0.59),night);
                float3 dye=mix(c1,c2,smoothstep(0.22,0.82,detail+0.4*edge-0.15));
                float4 glyphs=front.eval(xy)*(1.0-smoothstep(-0.103,-0.004,tide))
                            +next.eval(xy)*smoothstep(0.021,0.158,tide);
                return half4(mix(glyphs,float4(dye,1.0),sat(weight)*mix(0.92,0.69,night)));
            }
        """

        const val FIREFLIES = """
            uniform shader field;
            half4 main(float2 xy) {
                float2 uv=xy/size;
                float wind=0.122*sin(uv.y*7.6+grab*3.4)+0.27*(uv.y-0.5)*(grab-0.42)+0.038*sin(uv.y*18.7);
                float delta=1.27*p-0.135-(1.0-uv.x)*0.84-0.08-wind*0.69;
                float grain=(field.eval(floor(xy/size.x*171.0)+0.5).r-0.5)*0.08;
                float4 glyphs=front.eval(xy)*(1.0-smoothstep(-0.153,-0.012,delta+grain))
                            +next.eval(xy)*smoothstep(0.012,0.153,delta+grain);
                float3 glow=mix(float3(0.89,0.61,0.23),float3(0.96,0.705,0.36),night);
                return half4(mix(glyphs,float4(glow,1.0),0.085*bell(delta/0.086)));
            }
        """
    

        const val BLINDS = """
            half4 main(float2 xy) {
                float bands = 10.0;
                float v = xy.y / size.y;
                float idx = floor(v * bands);
                float f = fract(v * bands);
                float stagger = (idx / (bands - 1.0)) * 0.4;
                float t = sat(p * 1.4 - stagger);
                float fold = cos(t * PI);
                float bandCenter = (idx + 0.5) / bands * size.y;
                float2 src = float2(xy.x, bandCenter + (xy.y - bandCenter) * max(abs(fold), 0.07));
                float3 below = next.eval(src).rgb;
                float3 frontCol = front.eval(src).rgb;
                float3 base = mix(below, frontCol, step(0.0, fold));
                float foldGlow = sin(t * PI);
                float edgeShade = 0.20 * foldGlow * abs(f * 2.0 - 1.0);
                float3 c = base * (1.0 - edgeShade - 0.06 * foldGlow);
                c = shine(c, (0.18 * bell((f - 0.5) * 4.5) + 0.10 * night) * foldGlow);
                return half4(c, 1.0);
            }
        """

        const val WAVE = """
            half4 main(float2 xy) {
                float2 v = xy / size;
                float h = size.y / size.x, aa = 1.0 / size.x;
                float y = xy.y / size.y;
                float z = sin(PI * p);
                float ripple = 0.030 * sin(y * 19.0 - p * 9.0) + 0.016 * sin(y * 43.0 + p * 13.0);
                float edge = (1.0 - p) * 1.22 - 0.11 + ripple * z;
                float d = v.x - edge;
                float3 below = next.eval(xy).rgb;
                below *= 1.0 - z * (0.20 * exp(-max(d, 0.0) / 0.10) + 0.08 * exp(-max(d, 0.0) / 0.02));
                if (d > aa * 2.0) return half4(below, 1.0);
                float2 src = float2(v.x + z * 0.04 * sin(y * 24.0 + p * 14.0), v.y + z * 0.012 * cos(y * 18.0));
                src = float2(sat(src.x), sat(src.y));
                float cover = smoothstep(-aa, aa, -d);
                float3 c = front.eval(src * size).rgb;
                c = shine(c, 0.22 * z * exp(-max(d, 0.0) / 0.035) + 0.12 * bell((d + 0.02) / 0.02));
                c *= 1.0 - 0.14 * z * smoothstep(-0.25, 0.0, d);
                return half4(mix(below, c, cover), 1.0);
            }
        """

        const val MOSAIC = """
            uniform shader field;
            half4 main(float2 xy) {
                float cell = max(8.0, size.x * 0.034);
                float2 id = floor(xy / cell);
                float n = field.eval(id * 1.7 + 0.5).r;
                float diag = (id.x * cell / size.x) * 0.36 + (id.y * cell / size.y) * 0.32;
                float threshold = diag + n * 0.24;
                float t = p * 1.3 - 0.15;
                float reveal = smoothstep(threshold - 0.05, threshold + 0.05, t);
                float band = bell((t - threshold) / 0.11);
                float2 blockCenter = (id + 0.5) * cell;
                float2 samplePos = mix(xy, blockCenter, band * 0.9);
                float4 a = front.eval(samplePos);
                float4 b = next.eval(samplePos);
                return half4(mix(a, b, reveal));
            }
        """

        const val SAKURA_WASH = """
            uniform shader field;
            half4 main(float2 xy) {
                float2 uv = xy / size;
                float wave = 0.055 * sin(uv.y * 9.0 + p * 4.0) + 0.03 * sin(uv.y * 23.0 - p * 6.0);
                float edge = p * 1.3 - 0.15 - uv.x * 0.9 - wave;
                float n = (field.eval(floor(xy / size.x * 90.0) + 0.5).r - 0.5) * 0.05;
                float a = 1.0 - smoothstep(-0.08, 0.08, edge + n);
                float4 ink = front.eval(xy) * a + next.eval(xy) * (1.0 - a);
                float glow = 0.16 * bell(edge / 0.10) * sin(PI * p);
                float3 tint = mix(float3(0.95, 0.58, 0.70), float3(1.0, 0.74, 0.84), night);
                return half4(mix(ink.rgb, tint, glow * ink.a), sat(ink.a + glow * 0.35));
            }
        """

        const val SNOW_WASH = """
            uniform shader field;
            half4 main(float2 xy) {
                float2 uv = xy / size;
                float wave = 0.05 * sin(uv.y * 7.0 - p * 5.0) + 0.03 * sin(uv.x * 15.0 + uv.y * 12.0);
                float edge = p * 1.3 - 0.15 - uv.x * 0.9 + wave;
                float a = 1.0 - smoothstep(-0.09, 0.09, edge);
                float4 ink = front.eval(xy) * a + next.eval(xy) * (1.0 - a);
                float glow = 0.15 * bell(edge / 0.11) * sin(PI * p);
                float3 tint = mix(float3(0.58, 0.78, 0.92), float3(0.78, 0.90, 1.0), night);
                return half4(mix(ink.rgb, tint, glow * ink.a), sat(ink.a + glow * 0.3));
            }
        """

        const val STAR_WASH = """
            uniform shader field;
            half4 main(float2 xy) {
                float2 uv = xy / size;
                float wave = 0.045 * sin(uv.y * 11.0 + uv.x * 6.0 - p * 7.0);
                float edge = p * 1.3 - 0.15 - uv.x * 0.9 - wave;
                float n = (field.eval(floor(xy / size.x * 120.0) + 0.5).r - 0.5) * 0.06;
                float a = 1.0 - smoothstep(-0.07, 0.07, edge + n);
                float4 ink = front.eval(xy) * a + next.eval(xy) * (1.0 - a);
                float glow = 0.14 * bell(edge / 0.09) * sin(PI * p);
                float3 tint = mix(float3(0.95, 0.74, 0.30), float3(1.0, 0.86, 0.48), night);
                return half4(mix(ink.rgb, tint, glow * ink.a), sat(ink.a + glow * 0.3));
            }
        """
    }
}

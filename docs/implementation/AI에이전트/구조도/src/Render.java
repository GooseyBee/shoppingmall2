import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

/** 이 구조도에서 쓰는 SVG 도형과 텍스트를 고해상도 PNG로 출력한다. */
class Render {
    /** SVG 요소 e의 숫자 속성 key 값을 정수로 돌려준다(없으면 0). */
    static int n(Element e,String key) {
        var v=e.getAttribute(key);
        return v.isEmpty()?0:Integer.parseInt(v);
    }
    /** SVG 요소 e의 색 속성 key에서 #rrggbb 색을 찾아 돌려준다(없으면 거의 검정 #1a1a1a). */
    static Color color(Element e,String key) {
        var match=Pattern.compile("#[a-f0-9]{6}").matcher(e.getAttribute(key));
        return match.find()?Color.decode(match.group()):new Color(0x1a1a1a);
    }
    /** AI_운영센터_전체구조.svg를 읽어 사각형·선·글자를 args[0]배 크기로 그려 args[1] 이름의 PNG로 저장한다. */
    public static void main(String[] args) throws Exception {
        var factory=DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        var svg=factory.newDocumentBuilder().parse(new File("AI_운영센터_전체구조.svg")).getDocumentElement();
        int scale=Integer.parseInt(args[0]);
        var image=new BufferedImage(640*scale,744*scale,BufferedImage.TYPE_INT_RGB);
        var g=image.createGraphics();
        g.scale(scale,scale);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        var labels=new ArrayList<Rectangle2D>();
        for(Node node=svg.getFirstChild();node!=null;node=node.getNextSibling()){
            if(!(node instanceof Element e))continue;
            int x=n(e,"x"),y=n(e,"y");
            g.setStroke(new BasicStroke(1));
            g.setColor(color(e,"fill"));
            switch(e.getTagName()){
                case "rect" -> {
                    int r=n(e,"rx")*2;
                    g.fillRoundRect(x,y,n(e,"width"),n(e,"height"),r,r);
                    if(!e.getAttribute("stroke").equals("none")){
                        g.setColor(color(e,"stroke"));
                        g.drawRoundRect(x,y,n(e,"width"),n(e,"height"),r,r);
                    }
                }
                case "line" -> {
                    g.setColor(color(e,"stroke"));
                    int x1=n(e,"x1"),y1=n(e,"y1"),x2=n(e,"x2"),y2=n(e,"y2");
                    boolean arrow=e.hasAttribute("marker-end");
                    if(arrow)g.setStroke(e.hasAttribute("stroke-dasharray")?
                        new BasicStroke(1.2f,1,1,10,new float[]{1.5f,3.5f},0):new BasicStroke(1.2f));
                    g.drawLine(x1,y1,x2,y2);
                    if(arrow){
                        int b=y2+Integer.signum(y1-y2)*8;
                        g.fillPolygon(new int[]{x2,x2-4,x2+4},new int[]{y2,b,b},3);
                    }
                }
                case "text" -> {
                    String label=e.getTextContent();
                    boolean kr=label.matches(".*[가-힣].*");
                    String family=kr?(n(e,"font-weight")>=600?"AppleSDGothicNeo-Bold":"AppleSDGothicNeo-Medium"):"Menlo";
                    var font=new Font(family,!kr&&n(e,"font-weight")>=600?1:0,12).deriveFont(Float.parseFloat(e.getAttribute("font-size")));
                    if(font.canDisplayUpTo(label)!=-1)throw new Error("Missing font "+label);
                    if(e.hasAttribute("letter-spacing"))font=font.deriveFont(Map.of(java.awt.font.TextAttribute.TRACKING,0.1f));
                    var layout=new java.awt.font.TextLayout(label,font,g.getFontRenderContext());
                    float left=x-switch(e.getAttribute("text-anchor")){case "middle"->layout.getAdvance()/2;case "end"->layout.getAdvance();default->0f;};
                    var bounds=layout.getBounds();
                    var box=new Rectangle2D.Double(left+bounds.getX(),y+bounds.getY(),bounds.getWidth(),bounds.getHeight());
                    if(labels.stream().anyMatch(b->b.intersects(box)))throw new Error("Overlap "+label);
                    labels.add(box);
                    layout.draw(g,left,y);
                }
            }
        }
        g.dispose();
        ImageIO.write(image,"png",new File(args[1]));
    }
}

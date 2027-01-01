package me.ag2s.epublib.epub;

import android.util.Log;

import org.xml.sax.EntityResolver;
import org.xml.sax.InputSource;
import org.xmlpull.v1.XmlPullParserFactory;
import org.xmlpull.v1.XmlSerializer;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UnsupportedEncodingException;
import java.io.Writer;
import java.util.Objects;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import me.ag2s.epublib.Constants;

/**
 * Various low-level support methods for reading/writing epubs.
 *
 * @author paul.siegmann
 */
public class EpubProcessorSupport {

    private static final String TAG = EpubProcessorSupport.class.getName();

    protected static DocumentBuilderFactory documentBuilderFactory;

    static {
        init();
    }

    /**
     * container.xml / OPF / NCX 均使用非校验解析（setValidating(false)），外部 DTD 不应参与联网或文件加载。
     * 原实现用可变 previousLocation 拼 classpath 路径：相对文件名被展开成 file:// CWD 后拼出 "null/..."、
     * 只识别 "http:" 漏掉 "https:"、嵌套实体共享 previousLocation 导致错加载 .ent 后报 i18n 语法错。
     * 这里对外部实体统一返回空 InputSource：不访问网络与文件系统，同时保留文档内部 DOCTYPE 子集自定义实体。
     */
    static class EntityResolverImpl implements EntityResolver {

        @Override
        public InputSource resolveEntity(String publicId, String systemId) {
            InputSource empty = new InputSource(new StringReader(""));
            empty.setPublicId(publicId);
            if (systemId != null) empty.setSystemId(systemId);
            return empty;
        }
    }


    private static void init() {
        EpubProcessorSupport.documentBuilderFactory = DocumentBuilderFactory
                .newInstance();
        documentBuilderFactory.setNamespaceAware(true);
        documentBuilderFactory.setValidating(false);
    }

    public static XmlSerializer createXmlSerializer(OutputStream out)
            throws UnsupportedEncodingException {
        return createXmlSerializer(
                new OutputStreamWriter(out, Constants.CHARACTER_ENCODING));
    }

    public static XmlSerializer createXmlSerializer(Writer out) {
        XmlSerializer result = null;
        try {
            /*
             * Disable XmlPullParserFactory here before it doesn't work when
             * building native image using GraalVM
             */
            XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
            factory.setValidating(true);
            result = factory.newSerializer();

            //result = new KXmlSerializer();
            result.setFeature(
                    "http://xmlpull.org/v1/doc/features.html#indent-output", true);
            result.setOutput(out);
        } catch (Exception e) {
            Log.e(TAG,
                    "When creating XmlSerializer: " + e.getClass().getName() + ": " + e
                            .getMessage());
        }
        return result;
    }

    /**
     * Gets an EntityResolver that loads dtd's and such from the epub4j classpath.
     * In order to enable the loading of relative urls the given EntityResolver contains the previousLocation.
     * Because of a new EntityResolver is created every time this method is called.
     * Fortunately the EntityResolver created uses up very little memory per instance.
     *
     * @return an EntityResolver that loads dtd's and such from the epub4j classpath.
     */
    public static EntityResolver getEntityResolver() {
        return new EntityResolverImpl();
    }

    @SuppressWarnings("unused")
    public DocumentBuilderFactory getDocumentBuilderFactory() {
        return documentBuilderFactory;
    }

    /**
     * Creates a DocumentBuilder that looks up dtd's and schema's from epub4j's classpath.
     *
     * @return a DocumentBuilder that looks up dtd's and schema's from epub4j's classpath.
     */
    public static DocumentBuilder createDocumentBuilder() {
        DocumentBuilder result = null;
        try {
            result = documentBuilderFactory.newDocumentBuilder();
            result.setEntityResolver(getEntityResolver());
        } catch (ParserConfigurationException e) {
            Log.e(TAG, e.getMessage());
        }
        return result;
    }
}

package org.amllab.usb;
import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.hardware.usb.*;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.CRC32;

public class MainActivity extends Activity {
    TextView usbInfo, imageInfo;
    static final int PICK=11;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l=new LinearLayout(this); l.setOrientation(1); l.setPadding(24,24,24,24);
        TextView heading=new TextView(this); heading.setText("AML USB Burn Lab — 0.1"); heading.setTextSize(23); l.addView(heading);
        TextView warning=new TextView(this); warning.setText("Только предварительная проверка. Запись, стирание и загрузка DDR не реализованы."); l.addView(warning);
        Button scan=new Button(this); scan.setText("Обновить USB"); l.addView(scan);
        usbInfo=new TextView(this); l.addView(usbInfo);
        Button choose=new Button(this); choose.setText("Выбрать образ IMG"); l.addView(choose);
        imageInfo=new TextView(this); l.addView(imageInfo);
        scan.setOnClickListener(v->scan()); choose.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE); startActivityForResult(i,PICK);});
        ScrollView s=new ScrollView(this); s.addView(l); setContentView(s); scan();
    }
    void scan(){
        UsbManager m=(UsbManager)getSystemService(USB_SERVICE);
        StringBuilder s=new StringBuilder("USB Host: "+getPackageManager().hasSystemFeature("android.hardware.usb.host")+"\n");
        if(m==null){usbInfo.setText("USB service unavailable");return;}
        boolean aml=false;
        for(UsbDevice d:m.getDeviceList().values()){
            s.append(String.format(Locale.US,"VID %04X PID %04X, %d interfaces\n",d.getVendorId(),d.getProductId(),d.getInterfaceCount()));
            if(d.getVendorId()==0x1b8e&&d.getProductId()==0xc004) aml=true;
            for(int j=0;j<d.getInterfaceCount();j++){
                UsbInterface f=d.getInterface(j);
                for(int k=0;k<f.getEndpointCount();k++){
                    UsbEndpoint e=f.getEndpoint(k);
                    s.append(String.format(Locale.US,"  IF %d EP %02X type %d max %d\n",f.getId(),e.getAddress(),e.getType(),e.getMaxPacketSize()));
                }
            }
        }
        s.append(aml?"Amlogic USB ID найден. Режим прошивки ещё не подтверждён.":"Amlogic 1B8E:C004 не найден.");
        usbInfo.setText(s.toString());
    }
    @Override public void onResume(){super.onResume(); if(usbInfo!=null)scan();}
    @Override protected void onActivityResult(int r,int c,Intent data){
        super.onActivityResult(r,c,data);
        if(r!=PICK||c!=RESULT_OK||data==null||data.getData()==null)return;
        Uri u=data.getData(); imageInfo.setText("Проверка структуры и чтение файла...");
        new Thread(()->{String result;try{result=check(u);}catch(Exception e){result="Ошибка: "+e.getMessage();} final String text=result; runOnUiThread(()->imageInfo.setText(text));}).start();
    }
    static byte[] read(DataInputStream f,int n)throws IOException{byte[] b=new byte[n];f.readFully(b);return b;}
    static ByteBuffer le(byte[] b){return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);}
    static String name(byte[] b,int off,int n){int e=off;while(e<off+n&&b[e]!=0)e++;return new String(b,off,e-off,StandardCharsets.UTF_8);}
    String check(Uri u)throws IOException{
        try(InputStream in=getContentResolver().openInputStream(u)){
            if(in==null)throw new IOException("Не удалось открыть образ");
            DataInputStream f=new DataInputStream(new BufferedInputStream(in,65536));
            byte[] h=read(f,64); ByteBuffer b=le(h);
            long expected=Integer.toUnsignedLong(b.getInt(0)); int ver=b.getInt(4);
            if(b.getInt(8)!=0x27b51956)throw new IOException("Не контейнер Amlogic IMG");
            if(ver!=1&&ver!=2)throw new IOException("Неподдерживаемая версия IMG: "+ver);
            long size=b.getLong(12); long count=Integer.toUnsignedLong(b.getInt(24)); int names=ver==1?32:256; int entry=64+2*names;
            if(size<64||count==0||count>8192||count>(size-64)/entry)throw new IOException("Некорректный заголовок или таблица");
            long tableEnd=64+count*entry; CRC32 crc=new CRC32(); crc.update(h,4,60);
            StringBuilder out=new StringBuilder("Amlogic IMG v"+ver+"; "+count+" элементов; "+size+" байт\n");
            boolean adnl=false;
            for(int i=0;i<count;i++){
                byte[] a=read(f,entry);crc.update(a);ByteBuffer x=le(a);
                long offset=x.getLong(16), length=x.getLong(24);
                if(offset<0||length<0||offset>size||length>size-offset||(length>0&&offset<tableEnd))throw new IOException("Элемент "+i+" вне образа");
                String main=name(a,32,names), sub=name(a,32+names,names);
                if("usb_flow".equals(main)||"usb_flow".equals(sub))adnl=true;
                if(i<100)out.append(main).append(":").append(sub).append(" — ").append(length).append(" B\n");
            }
            byte[] chunk=new byte[65536]; long total=tableEnd; int n;
            while((n=f.read(chunk))!=-1){crc.update(chunk,0,n); total+=n; if(total>size)throw new IOException("Размер больше указанного в заголовке");}
            if(total!=size)throw new IOException("Неполный образ");
            out.append("USB flow: ").append(adnl?"есть":"не найден").append("\n");
            out.append(String.format(Locale.US,"CRC32 после первых 4 байт: %08X; поле заголовка: %08X\n",crc.getValue(),expected));
            out.append(crc.getValue()==expected?"CRC совпал.":"CRC не совпал или используется другой вариант контрольной суммы.");
            out.append("\nСовместимость платы, подписи и режима записи не подтверждены. Прошивка заблокирована.");
            return out.toString();
        }
    }
}

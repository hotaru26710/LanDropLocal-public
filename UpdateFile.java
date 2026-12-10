package local.landrop;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;
public class UpdateFile extends ContentProvider {
 static final Uri URI=Uri.parse("content://local.landrop.update/verified.apk");
 public boolean onCreate(){return true;}
 public String getType(Uri uri){return URI.equals(uri)?"application/vnd.android.package-archive":null;}
 public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
  if(!URI.equals(uri)||!"r".equals(mode))throw new FileNotFoundException();
  return ParcelFileDescriptor.open(new File(getContext().getCacheDir(),"verified.apk"),ParcelFileDescriptor.MODE_READ_ONLY);
 }
 public Cursor query(Uri u,String[] p,String s,String[] a,String order){
  if(!URI.equals(u))return null;
  String[] cols=p==null?new String[]{"_display_name","_size"}:p;
  android.database.MatrixCursor c=new android.database.MatrixCursor(cols);
  Object[] row=new Object[cols.length];
  for(int i=0;i<cols.length;i++){if("_display_name".equals(cols[i]))row[i]="LanDrop-Android.apk";if("_size".equals(cols[i]))row[i]=new File(getContext().getCacheDir(),"verified.apk").length();}
  c.addRow(row);return c;
 }
 public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
 public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
 public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
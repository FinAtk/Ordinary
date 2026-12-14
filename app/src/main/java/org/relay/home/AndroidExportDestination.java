package org.relay.home;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.os.Process;
import android.provider.DocumentsContract;

/** Review-only Android adapter. Do not add permissions to make a failed check pass. */
final class AndroidExportDestination {
    private AndroidExportDestination() {}
    static boolean allowed(Context context, Uri uri, int resultFlags) {
        try {
            if (uri == null || !ExportDestinationPolicy.shape(uri.getScheme(), uri.isHierarchical(),
                    uri.getEncodedAuthority(), uri.getAuthority(), uri.getEncodedPath(),
                    uri.getEncodedFragment(), context.getPackageName()+".files")) return false;
            boolean resultWrite=(resultFlags & Intent.FLAG_GRANT_WRITE_URI_PERMISSION)!=0;
            if (!resultWrite) return false;
            boolean granted=context.checkUriPermission(uri, Process.myPid(), Process.myUid(),
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==PackageManager.PERMISSION_GRANTED;
            if (!granted) return false;
            ProviderInfo provider=context.getPackageManager().resolveContentProvider(uri.getAuthority(),0);
            if (provider==null || provider.applicationInfo==null ||
                    context.getPackageName().equals(provider.packageName)) return false;
            return ExportDestinationPolicy.evidence(resultWrite,granted,
                    DocumentsContract.isDocumentUri(context,uri),provider.applicationInfo.uid,Process.myUid());
        } catch (RuntimeException ex) { return false; }
    }
}

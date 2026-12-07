package com.dfdx047.liquidfiles.shizuku;

import android.os.ParcelFileDescriptor;

interface IShizukuFileService {
    // Executa um comando shell com privilégio do Shizuku/Sui (uid 2000 ADB ou uid 0 root).
    // Retorna "codigo\u0001stdout\u0001stderr".
    String exec(String command);

    // Estado do privilégio ativo: -1=desconhecido, 2000=ADB, 0=root.
    int getPrivilegedUid();

    // Streams diretos via ParcelFileDescriptor (sem reflection em Shizuku.newProcess).
    ParcelFileDescriptor openReadFd(String path);

    ParcelFileDescriptor openWriteFd(String path, boolean append);

    void destroy();
}

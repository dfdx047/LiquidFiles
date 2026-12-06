package com.dfdx047.liquidfiles.shizuku;

interface IShizukuFileService {
    // Executa um comando shell com privilégio do Shizuku (uid 2000 ADB ou uid 0 root).
    // Retorna "codigo\u0001stdout\u0001stderr".
    String exec(String command);

    // Estado do privilégio ativo: 0=desconhecido, 2000=ADB, 0=root
    int getPrivilegedUid();
}
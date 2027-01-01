package dev.lyo.callrec.aidl;

/** La seule partie du service de Yet Another Dialer dont Open Flow se sert : lui demander de lancer notre part système. */
interface IRecorderService {
    boolean lend(String app, String ticket, int port, String word) = 103;
}

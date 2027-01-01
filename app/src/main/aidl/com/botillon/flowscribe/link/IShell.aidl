package com.botillon.flowscribe.link;

import android.os.ParcelFileDescriptor;

interface IShell {
    void destroy() = 16777114;
    String run(String command) = 1;
    /** Le micro, ouvert par le système : reste audible quand une autre application s'en sert déjà. PCM 16 bits mono. Null si Android refuse. */
    ParcelFileDescriptor openMic(int source, int sampleRate) = 2;
    void closeMic() = 3;
    int version() = 4;
    /** Relever l'application si Android la ferme. */
    void watch(boolean on) = 5;
}

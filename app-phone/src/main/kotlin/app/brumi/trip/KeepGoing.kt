package app.brumi.trip

import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * For the scopes that live as long as a trip or the car connection: an unexpected error in one task (an odd answer
 * from a server, say) is logged and ends only that task, instead of ending the app while someone is driving.
 * Network trouble is handled where it happens; this is the net under everything else.
 */
internal fun keepGoing(where: String) =
    CoroutineExceptionHandler { _, e -> Log.e("Brumi", "Onverwachte fout in $where", e) }

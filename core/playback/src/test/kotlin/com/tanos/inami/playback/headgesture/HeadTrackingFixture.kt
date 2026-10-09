package com.tanos.inami.playback.headgesture

/** The user's Buds4 Pro recording: `take,label,t_s,qx,qy,qz,qw,flag`, raw bud quaternions. */
object HeadTrackingFixture {

    data class Sample(val timeMs: Long, val raw: Quaternion) {
        val world: Quaternion get() = BudsWorldFrame.fromBuds(raw)
    }

    data class Take(val number: Int, val label: String, val samples: List<Sample>)

    val takes: List<Take> by lazy {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream(RESOURCE)) { "Missing $RESOURCE" }
        stream.bufferedReader().useLines { lines ->
            lines.drop(1)
                .filter(String::isNotBlank)
                .map { it.split(',') }
                .groupBy { it[0].toInt() to it[1] }
                .map { (key, rows) ->
                    Take(
                        number = key.first,
                        label = key.second,
                        samples = rows.map { row ->
                            Sample(
                                timeMs = (row[2].toDouble() * 1000).toLong(),
                                raw = Quaternion(row[3].toDouble(), row[4].toDouble(), row[5].toDouble(), row[6].toDouble()),
                            )
                        },
                    )
                }
                .sortedBy(Take::number)
                .toList()
        }
    }

    fun labelled(label: String): List<Take> = takes.filter { it.label == label }

    private const val RESOURCE = "headgesture/buds_headtracking_20261009_193522.csv"
}

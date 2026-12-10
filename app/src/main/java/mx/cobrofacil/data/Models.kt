package mx.cobrofacil.data
import androidx.room.*

@Entity data class Tx(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val qrId: String, val amount: Double, val concept: String,
    val createdAt: Long, val status: String, val origin: String // "TELEFONO" | "RELOJ"
)
@Dao interface TxDao {
    @Query("SELECT * FROM Tx ORDER BY createdAt DESC") fun all(): kotlinx.coroutines.flow.Flow<List<Tx>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(t: Tx)
    @Query("DELETE FROM Tx WHERE qrId = :id") suspend fun deleteByQr(id: String)
    @Query("UPDATE Tx SET status = :s WHERE qrId = :id") suspend fun setStatus(id: String, s: String)
}
@Database(entities = [Tx::class], version = 1) abstract class Db : RoomDatabase() { abstract fun dao(): TxDao }
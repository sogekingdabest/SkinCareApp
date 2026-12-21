package com.monsteraltech.skincare.body.mole.adapter
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.monsteraltech.skincare.R
import com.monsteraltech.skincare.body.mole.util.ImageLoadingUtil
import com.monsteraltech.skincare.body.mole.model.AnalysisData
import com.monsteraltech.skincare.body.mole.performance.LazyImageLoader
import com.monsteraltech.skincare.body.mole.util.RiskLevelTranslator
import java.text.SimpleDateFormat
import java.util.Locale
class AnalysisHistoryAdapter(
    private val context: Context,
    private var analysisList: List<AnalysisData>,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
    private val onItemClick: (AnalysisData) -> Unit
) : RecyclerView.Adapter<AnalysisHistoryAdapter.ViewHolder>() {
    private val lazyImageLoader = LazyImageLoader(context, coroutineScope)
    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val analysisImageView: ImageView = view.findViewById(R.id.analysisImageView)
        val riskIndicator: View = view.findViewById(R.id.riskIndicator)
        val combinedScoreText: TextView = view.findViewById(R.id.combinedScoreText)
        val riskLevelText: TextView = view.findViewById(R.id.riskLevelText)
        val aiProbabilityText: TextView = view.findViewById(R.id.aiProbabilityText)
        val dateText: TextView = view.findViewById(R.id.analysisDateText)
        val recommendationText: TextView = view.findViewById(R.id.recommendationText)
        val abcdeTotalScore: TextView = view.findViewById(R.id.abcdeTotalScore)
        val viewDetailsButton: com.google.android.material.button.MaterialButton = view.findViewById(R.id.viewDetailsButton)
        val asymmetryProgress: com.google.android.material.progressindicator.LinearProgressIndicator = view.findViewById(R.id.asymmetryProgress)
        val borderProgress: com.google.android.material.progressindicator.LinearProgressIndicator = view.findViewById(R.id.borderProgress)
        val colorProgress: com.google.android.material.progressindicator.LinearProgressIndicator = view.findViewById(R.id.colorProgress)
        val diameterProgress: com.google.android.material.progressindicator.LinearProgressIndicator = view.findViewById(R.id.diameterProgress)
        val evolutionProgress: com.google.android.material.progressindicator.LinearProgressIndicator = view.findViewById(R.id.evolutionProgress)
        val asymmetryScore: TextView = view.findViewById(R.id.asymmetryScore)
        val borderScore: TextView = view.findViewById(R.id.borderScore)
        val colorScore: TextView = view.findViewById(R.id.colorScore)
        val diameterScore: TextView = view.findViewById(R.id.diameterScore)
        val evolutionScore: TextView = view.findViewById(R.id.evolutionScore)
        val asymmetryLayout: android.widget.LinearLayout = view.findViewById(R.id.asymmetryLayout)
        val borderLayout: android.widget.LinearLayout = view.findViewById(R.id.borderLayout)
        val colorLayout: android.widget.LinearLayout = view.findViewById(R.id.colorLayout)
        val diameterLayout: android.widget.LinearLayout = view.findViewById(R.id.diameterLayout)
        val evolutionLayout: android.widget.LinearLayout = view.findViewById(R.id.evolutionLayout)
    }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_analysis_history_simple, parent, false)
        return ViewHolder(view)
    }
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val analysis = analysisList[position]
        val date = java.util.Date.from(analysis.createdAt)
        val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale("es", "ES"))
        holder.dateText.text = dateFormat.format(date)
        val recyclerView = holder.itemView.parent as? RecyclerView
        if (recyclerView != null) {
            lazyImageLoader.loadImageLazy(
                imageView = holder.analysisImageView,
                imageUrl = analysis.imageUrl,
                recyclerView = recyclerView,
                config = LazyImageLoader.Configs.forAnalysisHistory()
            )
        } else {
            if (analysis.imageUrl.isNotEmpty()) {
                if (analysis.imageUrl.startsWith("http")) {
                    Glide.with(context)
                        .load(analysis.imageUrl)
                        .placeholder(R.drawable.ic_image_placeholder)
                        .into(holder.analysisImageView)
                } else {
                    val imageSource = ImageLoadingUtil.getImageSource(context, analysis.imageUrl)
                    Glide.with(context)
                        .load(imageSource)
                        .placeholder(R.drawable.ic_image_placeholder)
                        .into(holder.analysisImageView)
                }
            }
        }
        val combinedScore = analysis.combinedScore
        if (combinedScore > 0f) {
            holder.combinedScoreText.text = String.format("%.1f%%", combinedScore * 100)
        } else {
            holder.combinedScoreText.text = "--"
        }
        if (analysis.aiProbability > 0f && analysis.aiConfidence > 0f) {
            holder.aiProbabilityText.text = com.monsteraltech.skincare.analysis.ExperimentalScorePresentation.ai(analysis.aiProbability)
            holder.aiProbabilityText.visibility = View.VISIBLE
        } else {
            holder.aiProbabilityText.visibility = View.GONE
        }
        displayRiskLevel(holder, analysis.riskLevel)
        displayABCDEScoresDetailed(holder, analysis)
        if (analysis.recommendation.isNotEmpty()) {
            holder.recommendationText.text = analysis.recommendation
            holder.recommendationText.visibility = View.VISIBLE
        } else {
            holder.recommendationText.visibility = View.GONE
        }
        holder.viewDetailsButton.setOnClickListener {
            onItemClick(analysis)
        }
        holder.itemView.setOnClickListener {
            onItemClick(analysis)
        }
    }
    private fun displayRiskLevel(holder: ViewHolder, riskLevel: String) {
        if (riskLevel.isNotEmpty()) {
            val translatedRiskLevel = RiskLevelTranslator.translateRiskLevel(context, riskLevel)
            holder.riskLevelText.text = "Riesgo: $translatedRiskLevel"
            holder.riskIndicator.visibility = View.VISIBLE
            val colorRes = RiskLevelTranslator.getRiskLevelColor(riskLevel)
            val color = ContextCompat.getColor(context, colorRes)
            holder.riskLevelText.setTextColor(color)
            holder.riskIndicator.setBackgroundColor(color)
        } else {
            holder.riskLevelText.text = "Riesgo: --"
            holder.riskIndicator.visibility = View.GONE
        }
    }
    private fun displayABCDEScoresDetailed(holder: ViewHolder, analysis: AnalysisData) {
        val scores = analysis.abcdeScores
        if (scores.totalScore > 0f || scores.asymmetryScore > 0f ||
            scores.borderScore > 0f || scores.colorScore > 0f || (scores.diameterScore ?: 0f) > 0f) {
            if (scores.asymmetryScore >= 0f) {
                holder.asymmetryLayout.visibility = View.VISIBLE
                holder.asymmetryScore.text = "${String.format("%.1f", scores.asymmetryScore)}/2"
                holder.asymmetryProgress.progress = ((scores.asymmetryScore / 2f) * 100).toInt()
            } else {
                holder.asymmetryLayout.visibility = View.GONE
            }
            if (scores.borderScore >= 0f) {
                holder.borderLayout.visibility = View.VISIBLE
                holder.borderScore.text = "${String.format("%.1f", scores.borderScore)}/8"
                holder.borderProgress.progress = ((scores.borderScore / 8f) * 100).toInt()
            } else {
                holder.borderLayout.visibility = View.GONE
            }
            if (scores.colorScore >= 0f) {
                holder.colorLayout.visibility = View.VISIBLE
                holder.colorScore.text = "${String.format("%.1f", scores.colorScore)}/6"
                holder.colorProgress.progress = ((scores.colorScore / 6f) * 100).toInt()
            } else {
                holder.colorLayout.visibility = View.GONE
            }
            val diameterScore = scores.diameterScore
            holder.diameterLayout.visibility = View.VISIBLE
            holder.diameterProgress.visibility = if (diameterScore == null) View.INVISIBLE else View.VISIBLE
            if (diameterScore == null) {
                holder.diameterScore.setText(R.string.analysis_diameter_not_measured)
            } else {
                holder.diameterScore.text = "${String.format("%.1f", diameterScore)}/5"
                holder.diameterProgress.progress = ((diameterScore / 5f) * 100).toInt()
            }
            scores.evolutionScore?.let { evolutionScoreValue ->
                if (evolutionScoreValue > 0f) {
                    holder.evolutionLayout.visibility = View.VISIBLE
                    holder.evolutionScore.text = "${String.format("%.1f", evolutionScoreValue)}/3"
                    holder.evolutionProgress.progress = ((evolutionScoreValue / 3f) * 100).toInt()
                } else {
                    holder.evolutionLayout.visibility = View.GONE
                }
            } ?: run {
                holder.evolutionLayout.visibility = View.GONE
            }
            if (scores.totalScore > 0f) {
                holder.abcdeTotalScore.text = "Score ABCDE Total: ${String.format("%.1f", scores.totalScore)}"
            } else {
                holder.abcdeTotalScore.text = "Score ABCDE Total: --"
            }
        } else {
            holder.asymmetryLayout.visibility = View.GONE
            holder.borderLayout.visibility = View.GONE
            holder.colorLayout.visibility = View.GONE
            holder.diameterLayout.visibility = View.GONE
            holder.evolutionLayout.visibility = View.GONE
            holder.abcdeTotalScore.text = "Score ABCDE Total: --"
        }
    }
    override fun onViewRecycled(holder: ViewHolder) {
        lazyImageLoader.cancelLoad(holder.analysisImageView)
        super.onViewRecycled(holder)
    }
    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        lazyImageLoader.cancelAllLoads()
        super.onDetachedFromRecyclerView(recyclerView)
    }
    override fun getItemCount() = analysisList.size
    fun updateData(newList: List<AnalysisData>) {
        analysisList = newList
        notifyDataSetChanged()
    }
}

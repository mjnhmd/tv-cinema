package com.fongmi.android.tv.ui.holder;

import android.view.View;
import android.view.ViewGroup;

import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.CinemaSearchCardBinding;
import com.fongmi.android.tv.ui.base.BaseVodHolder;
import com.fongmi.android.tv.ui.custom.PosterTitleMarquee;
import com.fongmi.android.tv.ui.presenter.VodPresenter;
import com.fongmi.android.tv.utils.ImgUtil;
import com.fongmi.android.tv.utils.ResUtil;

/** Horizontal multi-source search card: small left poster + structured 3-line right info. */
public final class CinemaSearchCardHolder extends BaseVodHolder {
    private final CinemaSearchCardBinding binding;
    private final VodPresenter.OnClickListener listener;
    private final PosterTitleMarquee titleMarquee;

    public CinemaSearchCardHolder(CinemaSearchCardBinding binding, VodPresenter.OnClickListener listener, int[] size) {
        super(binding.getRoot());
        this.binding = binding;
        this.listener = listener;
        ViewGroup.LayoutParams rootParams = binding.getRoot().getLayoutParams();
        rootParams.width = size[0];
        rootParams.height = size[1];
        binding.poster.setClipToOutline(true);
        binding.image.setClipToOutline(true);
        int textArea = Math.max(ResUtil.dp2px(88), size[0] - ResUtil.dp2px(96));
        binding.site.setMaxWidth(Math.max(ResUtil.dp2px(60), (int) (textArea * 0.65f)));
        titleMarquee = PosterTitleMarquee.bindWithFixedHeight(binding.name);
    }

    @Override public void initView(Vod item) {
        binding.name.setText(item.getName());
        titleMarquee.refresh();
        String site = item.getSiteName();
        boolean hasSite = !site.isEmpty();
        binding.site.setText(site);
        binding.site.setVisibility(hasSite ? View.VISIBLE : View.GONE);
        String info = formatMetaInfo(item.getYear(), item.getScore(), hasSite);
        binding.info.setText(info);
        binding.info.setVisibility(info.isEmpty() ? View.GONE : View.VISIBLE);
        if (binding.info.getLayoutParams() instanceof ViewGroup.MarginLayoutParams params) {
            params.setMarginStart(hasSite ? ResUtil.dp2px(6) : 0);
            binding.info.setLayoutParams(params);
        }
        updateSourceSummary(item);
        binding.getRoot().setOnClickListener(view -> listener.onItemClick(item, binding.image));
        binding.getRoot().setOnLongClickListener(view -> listener.onLongClick(item));
        ImgUtil.load(item.getName(), item.getPic(), binding.image);
    }

    @Override public void updateSourceSummary(Vod item) {
        String remark = formatRemark(item.getRemarks(), item.getSourceCount(), item.getSourceSummary());
        binding.remark.setText(remark);
        binding.remark.setVisibility(remark.isEmpty() ? View.GONE : View.VISIBLE);
        boolean hasMeta = binding.site.getVisibility() == View.VISIBLE
                || binding.info.getVisibility() == View.VISIBLE
                || !remark.isEmpty();
        binding.metadata.setVisibility(hasMeta ? View.VISIBLE : View.GONE);
        binding.getRoot().setContentDescription(item.getName() + " " + item.getSiteName()
                + " " + binding.info.getText() + " " + remark);
    }

    @Override public void unbind() {
        ImgUtil.clear(binding.image);
    }

    public static String formatMetaInfo(String year, String score, boolean hasSite) {
        String y = year == null ? "" : year.trim();
        String s = score == null ? "" : score.trim();
        String core;
        if (!y.isEmpty() && !s.isEmpty()) core = y + " · ★ " + s;
        else if (!y.isEmpty()) core = y;
        else if (!s.isEmpty()) core = "★ " + s;
        else return "";
        return hasSite ? "· " + core : core;
    }

    public static String formatRemark(String remarks, int sourceCount, String sourceSummary) {
        String r = remarks == null ? "" : remarks.trim();
        String s = sourceSummary == null ? "" : sourceSummary.trim();
        if (sourceCount <= 1) return r;
        if (r.isEmpty()) return s;
        if (s.isEmpty() || r.equals(s)) return r;
        return r + " · " + s;
    }
}

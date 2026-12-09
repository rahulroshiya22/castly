import { useRef, useState } from 'react';
import gsap from 'gsap';
import { ScrollTrigger } from 'gsap/ScrollTrigger';
import { useGSAP } from '@gsap/react';
import { SETUP_STEPS } from '@/data/siteContent';

gsap.registerPlugin(useGSAP, ScrollTrigger);

export default function SetupWalkthrough() {
  const containerRef = useRef<HTMLDivElement>(null);
  const [activeStep, setActiveStep] = useState(0);

  useGSAP(
    () => {
      const mm = gsap.matchMedia();

      mm.add('(min-width: 768px) and (prefers-reduced-motion: no-preference)', () => {
        const cards = gsap.utils.toArray<HTMLElement>('.setup-step-card');
        cards.forEach((card, idx) => {
          ScrollTrigger.create({
            trigger: card,
            start: 'top center+=60',
            end: 'bottom center',
            onEnter: () => setActiveStep(idx),
            onEnterBack: () => setActiveStep(idx),
          });
        });

        gsap.from('.setup-step-card', {
          opacity: 0,
          y: 24,
          duration: 0.65,
          stagger: 0.12,
          ease: 'power2.out',
          scrollTrigger: {
            trigger: containerRef.current,
            start: 'top 80%',
            once: true,
          },
        });
      });

      return () => mm.revert();
    },
    { scope: containerRef }
  );

  return (
    <div ref={containerRef} className="grid grid-cols-1 gap-8 md:grid-cols-12 md:items-start">
      {/* Left Sticky Status Preview on Desktop */}
      <div className="md:sticky md:top-28 md:col-span-5">
        <div className="luxury-glass luxury-gold-border rounded-3xl p-6 sm:p-7">
          <div className="text-[11px] font-bold tracking-widest text-[#E5B95C] uppercase">
            Step {SETUP_STEPS[activeStep]?.step} Active
          </div>
          <h3 className="mt-2 text-2xl font-extrabold text-[#F8F6F0]">
            {SETUP_STEPS[activeStep]?.title}
          </h3>
          <p className="mt-2 text-sm leading-relaxed text-[#B4B0A6]">
            {SETUP_STEPS[activeStep]?.detail}
          </p>

          <div className="mt-6 flex items-center gap-2">
            {SETUP_STEPS.map((s, idx) => (
              <button
                key={s.step}
                type="button"
                onClick={() => setActiveStep(idx)}
                className={`h-2 flex-1 cursor-pointer rounded-full transition-all duration-300 ${
                  idx === activeStep ? 'bg-gold-metallic' : 'bg-[#1D1F2A]'
                }`}
                aria-label={`Highlight setup step ${s.step}`}
              />
            ))}
          </div>
        </div>
      </div>

      {/* Right Scroll-Linked Step Cards */}
      <div className="space-y-4 md:col-span-7">
        {SETUP_STEPS.map((s, idx) => {
          const isCurrent = idx === activeStep;
          return (
            <div
              key={s.step}
              onClick={() => setActiveStep(idx)}
              className={`setup-step-card cursor-pointer rounded-3xl border p-6 transition-[border-color,background-color,box-shadow] duration-300 ${
                isCurrent
                  ? 'border-[#E5B95C]/60 bg-[#14161F] shadow-[0_12px_34px_-12px_rgba(229,193,88,0.28)]'
                  : 'border-[#E5B95C]/18 bg-[#0C0D12]/90 hover:border-[#E5B95C]/40'
              }`}
            >
              <div className="flex items-center gap-4">
                <span
                  className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl font-mono text-sm font-bold ${
                    isCurrent
                      ? 'bg-[#E5B95C] text-[#060506]'
                      : 'border border-[#E5B95C]/30 bg-[#060506] text-[#E5B95C]'
                  }`}
                >
                  {s.step}
                </span>
                <div>
                  <h4 className="text-lg font-bold text-[#F8F6F0]">{s.title}</h4>
                  <p className="mt-1 text-sm text-[#B4B0A6]">{s.caption}</p>
                </div>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}

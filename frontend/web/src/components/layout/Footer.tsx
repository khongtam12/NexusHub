export default function Footer() {
  return (
    <footer className="border-t border-slate-200 bg-white">
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8 py-10">
        <div className="flex flex-col md:flex-row items-start md:items-center justify-between gap-6">
          <div>
            <div className="font-semibold text-slate-900">AI Helpdesk</div>
            <div className="text-sm text-slate-500 mt-1">
              © {new Date().getFullYear()} AI Helpdesk. All rights reserved.
            </div>
          </div>

          <div className="flex flex-wrap gap-4 text-sm text-slate-600">
            <button type="button" className="hover:text-slate-900">
              Privacy
            </button>
            <button type="button" className="hover:text-slate-900">
              Terms
            </button>
            <button type="button" className="hover:text-slate-900">
              Contact
            </button>
          </div>
        </div>
      </div>
    </footer>
  );
}

